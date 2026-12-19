package com.e03.launcher.core.key

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.lang.reflect.Proxy

/** 反射订阅 ECarX car_signal 实体方向键信号：29500=上一曲/下一曲，29502=播放暂停。 */
object CarSignalWatcher {
    private const val SIGNAL_MEDIA = 29500
    private const val SIGNAL_MEDIA_SET = 29502

    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var app: Context? = null
    private var car: Any? = null
    private var manager: Any? = null
    private var callback: Any? = null

    /** 29500: 1=上一曲，2=下一曲；29502: 1=按下（0=抬起）。 */
    fun mediaKeyOf(signal: Int, value: Int): Int? = when (signal) {
        SIGNAL_MEDIA -> when (value) {
            1 -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            2 -> KeyEvent.KEYCODE_MEDIA_NEXT
            else -> null
        }
        SIGNAL_MEDIA_SET -> if (value == 1) KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE else null
        else -> null
    }

    @Synchronized
    fun sync(context: Context, enabled: Boolean) {
        if (!enabled) {
            stop()
            return
        }
        if (app != null) return
        val ctx = context.applicationContext ?: context
        val carCls = runCatching { Class.forName("ecarx.car.ECarXCar") }.getOrNull() ?: return
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                main.post { if (app != null) register() }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                main.post {
                    manager = null
                    callback = null
                }
            }
        }
        val created = runCatching {
            carCls.getMethod("createCar", Context::class.java, ServiceConnection::class.java)
                .invoke(null, ctx, conn)
        }.getOrNull() ?: return
        app = ctx
        car = created
        runCatching { carCls.getMethod("connect").invoke(created) }.onFailure {
            Logx.w(LogTags.KEYS, "car_signal 连接失败", "err" to (it.cause?.toString() ?: it.toString()))
            stop()
            return
        }
        main.postDelayed({ if (app != null && manager == null) register() }, 1500L)
    }

    private fun register() {
        if (manager != null) return
        val c = car ?: return
        val m = runCatching {
            c.javaClass.getMethod("getCarManager", String::class.java).invoke(c, "car_signal")
        }.getOrNull() ?: return
        runCatching {
            val filterCls = Class.forName("ecarx.car.hardware.signal.SignalFilter")
            val filter = filterCls.getConstructor().newInstance()
            val add = filterCls.getMethod("add", Integer::class.java)
            add.invoke(filter, SIGNAL_MEDIA)
            add.invoke(filter, SIGNAL_MEDIA_SET)
            val cbCls = Class.forName("ecarx.car.hardware.signal.CarSignalManager\$CarSignalEventCallback")
            val proxy = Proxy.newProxyInstance(cbCls.classLoader, arrayOf(cbCls)) { p, method, args ->
                when (method.name) {
                    "onChangeEvent" -> if (args != null && args.isNotEmpty()) onProperty(args[0])
                    "hashCode" -> return@newProxyInstance System.identityHashCode(p)
                    "equals" -> return@newProxyInstance p === args?.getOrNull(0)
                    "toString" -> return@newProxyInstance "CarSignalWatcherCallback"
                }
                null
            }
            val reg = m.javaClass.methods.firstOrNull {
                it.name == "registerCallback" && it.parameterTypes.size == 2
            } ?: return
            reg.invoke(m, proxy, filter)
            manager = m
            callback = proxy
            Logx.i(LogTags.KEYS, "car_signal 已订阅", "signals" to "29500,29502")
        }.onFailure {
            Logx.w(LogTags.KEYS, "car_signal 订阅失败", "err" to (it.cause?.toString() ?: it.toString()))
        }
    }

    private fun onProperty(property: Any?) {
        if (property == null) return
        val signal = runCatching {
            (property.javaClass.getMethod("getPropertyId").invoke(property) as? Number)?.toInt()
        }.getOrNull() ?: return
        val value = runCatching {
            (property.javaClass.getMethod("getValue").invoke(property) as? Number)?.toInt()
        }.getOrNull() ?: return
        val key = mediaKeyOf(signal, value) ?: return
        main.post {
            val ctx = app ?: return@post
            if (Prefs(ctx).mediaKeyTakeover) OemKeyReceiver.handleMedia(ctx, key, "CarSignal")
        }
    }

    @Synchronized
    private fun stop() {
        val m = manager
        val cb = callback
        if (m != null && cb != null) runCatching {
            m.javaClass.methods.firstOrNull {
                it.name == "unregisterCallback" && it.parameterTypes.size == 1
            }?.invoke(m, cb)
        }
        runCatching { car?.let { it.javaClass.getMethod("disconnect").invoke(it) } }
        manager = null
        callback = null
        car = null
        app = null
    }
}
