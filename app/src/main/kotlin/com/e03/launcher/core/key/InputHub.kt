package com.e03.launcher.core.key

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** 共享 AdaptAPI Input 拦截实例；不可用时返回失败状态，由 HOME intent 兜底。 */
object InputHub {
    interface Listener {
        fun onKeyPressed(keyCode: Int): Boolean
        fun onKeyReleased(keyCode: Int): Boolean
    }

    private const val CLS_INPUT = "com.ecarx.xui.adaptapi.input.Input"
    private const val CLS_CALLBACK = "com.ecarx.xui.adaptapi.input.IKeyCallback"

    private val main = Handler(Looper.getMainLooper())
    private val listenersByKey = ConcurrentHashMap<Int, CopyOnWriteArrayList<Listener>>()
    private val statusListeners = CopyOnWriteArrayList<() -> Unit>()
    private val retryDelays = longArrayOf(1_000L, 2_000L, 5_000L, 10_000L)

    @Volatile private var app: Context? = null
    @Volatile private var input: Any? = null
    @Volatile private var callback: Any? = null
    @Volatile private var accepted: Set<Int> = emptySet()
    @Volatile private var lastFailure: String? = null
    @Volatile var statusText: String = "未启动"
        private set
    private var retryIndex = 0

    private val retry = Runnable { sync() }

    fun addStatusListener(listener: () -> Unit) { statusListeners.addIfAbsent(listener) }
    fun removeStatusListener(listener: () -> Unit) { statusListeners.remove(listener) }
    fun acceptedKeys(): IntArray = accepted.toIntArray()
    fun failure(): String? = lastFailure
    fun isKeyAccepted(code: Int): Boolean = input != null && accepted.contains(code)

    @Synchronized
    fun register(context: Context, keys: IntArray, listener: Listener): IntArray {
        app = context.applicationContext ?: context
        for (key in keys) {
            listenersByKey.getOrPut(key) { CopyOnWriteArrayList() }.addIfAbsent(listener)
        }
        retryIndex = 0
        main.removeCallbacks(retry)
        sync()
        return keys.filter { accepted.contains(it) }.toIntArray()
    }

    @Synchronized
    fun unregister(listener: Listener) {
        val iterator = listenersByKey.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.remove(listener)
            if (entry.value.isEmpty()) iterator.remove()
        }
        if (listenersByKey.isEmpty()) {
            main.removeCallbacks(retry)
            retryIndex = 0
        }
    }

    @Synchronized
    private fun sync() {
        val ctx = app ?: return
        val wanted = listenersByKey.keys.toIntArray()
        if (wanted.isEmpty()) return
        val ok = runCatching {
            val inputCls = Class.forName(CLS_INPUT, false, ctx.classLoader)
            val callbackCls = Class.forName(CLS_CALLBACK, false, ctx.classLoader)
            val instance = input ?: inputCls.getMethod("create", Context::class.java).invoke(null, ctx)
                ?.also { input = it } ?: error("Input.create 返回 null")
            val cb = callback ?: Proxy.newProxyInstance(callbackCls.classLoader, arrayOf(callbackCls)) { _, method, args ->
                val code = (args?.firstOrNull() as? Int)
                when (method.name) {
                    "onKeyPressed" -> code?.let { dispatch(it, true) } ?: false
                    "onKeyReleased" -> code?.let { dispatch(it, false) } ?: false
                    "toString" -> "E03InputCallback"
                    "hashCode" -> System.identityHashCode(this)
                    "equals" -> false
                    else -> null
                }
            }.also { callback = it }
            val request = inputCls.getMethod("requestKeysInterception", IntArray::class.java, callbackCls)
            val toRequest = wanted.filter { !accepted.contains(it) }.toIntArray()
            if (toRequest.isNotEmpty()) {
                val result = request.invoke(instance, toRequest, cb) as? IntArray
                    ?: error("requestKeysInterception 返回 null")
                accepted = accepted + result.toSet()
            }
            lastFailure = null
            statusText = if (wanted.any { it in accepted }) "固件返回键码 ${wanted.filter { it in accepted }.sorted().joinToString(", ")}"
            else "已注册但固件未放行（白名单：${accepted.joinToString(",").ifEmpty { "空" }}）"
            true
        }.getOrElse { err ->
            lastFailure = "${err.javaClass.simpleName}: ${err.message}"
            statusText = "不可用：$lastFailure"
            false
        }
        statusListeners.forEach { runCatching { it() } }
        if (!ok && listenersByKey.isNotEmpty()) {
            val delay = retryDelays.getOrNull(retryIndex++)
            if (delay != null) main.postDelayed(retry, delay)
        }
    }

    private fun dispatch(code: Int, pressed: Boolean): Boolean {
        var handled = false
        listenersByKey[code]?.forEach { listener ->
            val consumed = runCatching {
                if (pressed) listener.onKeyPressed(code) else listener.onKeyReleased(code)
            }.getOrDefault(false)
            handled = handled || consumed
        }
        return handled
    }
}
