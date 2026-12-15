package com.e03.launcher.core.live

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.e03.launcher.core.WeatherState
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** 精简天气桥：定位 + open-meteo + 逆地理编码；无权限 / 无网络时保留模拟数据。 */
object WeatherBridge {
    private const val TAG = "E03Weather"
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "e03-weather") }
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var current: WeatherState? = null
        private set

    fun start(context: Context) {
        refresh(context.applicationContext)
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        executor.execute {
            val result = runCatching { fetch(app) }.getOrElse {
                Log.d(TAG, "天气刷新失败: ${it.javaClass.simpleName}")
                null
            }
            result?.let { main.post { current = it } }
        }
    }

    private fun fetch(context: Context): WeatherState? {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val location = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .firstNotNullOfOrNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            ?: return null
        val lat = location.latitude
        val lon = location.longitude
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null

        val weather = getJson("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code")
            ?.optJSONObject("current") ?: return null
        val temp = weather.optDouble("temperature_2m", Double.NaN).toIntOrNull() ?: return null
        val code = weather.optInt("weather_code", -1)
        val airJson = getJson("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi")
            ?.optJSONObject("current")
        val air = aqiLabel(airJson?.optInt("us_aqi", -1) ?: -1)
        val city = getJson("https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=$lat&longitude=$lon&localityLanguage=zh")
            ?.let { json -> listOf("city", "locality", "principalSubdivision").firstNotNullOfOrNull { json.optString(it).takeIf(String::isNotBlank) } }
            ?: "当前位置"
        return WeatherState(
            city = city,
            tempC = temp,
            condition = weatherLabel(code),
            airQuality = air,
            altitudeM = if (location.hasAltitude()) location.altitude.toInt() else 0,
        )
    }

    private fun getJson(url: String): JSONObject? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 6000
        connection.readTimeout = 6000
        connection.requestMethod = "GET"
        connection.inputStream.use { stream ->
            BufferedReader(stream.reader()).use { it.readText() }
        }.let(::JSONObject)
    }.getOrNull()

    internal fun weatherLabel(code: Int): String = when (code) {
        0 -> "晴"
        1, 2 -> "多云"
        3 -> "阴"
        45, 48 -> "雾"
        in 51..57, in 80..82 -> "小雨"
        in 61..67 -> "中雨"
        in 71..77 -> "雪"
        95, 96, 99 -> "雷阵雨"
        else -> "天气未知"
    }

    internal fun aqiLabel(aqi: Int): String = when {
        aqi < 0 -> "空气未知"
        aqi <= 50 -> "空气优"
        aqi <= 100 -> "空气良"
        aqi <= 150 -> "空气轻度污染"
        else -> "空气重度污染"
    }

    private fun Double.toIntOrNull(): Int? = if (isNaN() || isInfinite()) null else toInt()
}
