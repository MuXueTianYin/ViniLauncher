package com.e03.launcher.core.live

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.e03.launcher.core.LightSensorPolicy

/** 环境光传感器桥（跟随光感）：TYPE_LIGHT 采样 + 迟滞；没有传感器时 dark 保持 null，由上层回退。 */
object LightSensorBridge {
    @Volatile
    var dark: Boolean? = null
        private set

    @Volatile
    var lux: Float? = null
        private set

    @Volatile
    var available: Boolean = false
        private set

    private var registered = false
    private var manager: SensorManager? = null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type != Sensor.TYPE_LIGHT) return
            val value = event.values.getOrNull(0) ?: return
            lux = value
            dark = LightSensorPolicy.next(dark, value)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    fun start(context: Context) {
        if (registered) return
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        available = sensor != null
        if (sm == null || sensor == null) {
            dark = null
            lux = null
            return
        }
        manager = sm
        registered = runCatching {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }.getOrDefault(false)
    }

    fun stop() {
        if (!registered) return
        runCatching { manager?.unregisterListener(listener) }
        registered = false
        manager = null
        dark = null
        lux = null
    }
}
