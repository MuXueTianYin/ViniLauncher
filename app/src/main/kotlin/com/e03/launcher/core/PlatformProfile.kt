package com.e03.launcher.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.util.DisplayMetrics
import android.view.WindowManager

enum class CarPlatform(val label: String) {
    E03("E03"),
    E820A("820A"),
}

/** 纯 Kotlin 平台策略：与 Android 框架解耦，可 JVM 单测。 */
object PlatformRules {
    const val OVERRIDE_AUTO = 0
    const val OVERRIDE_E03 = 1
    const val OVERRIDE_E820A = 2

    /**
     * 车机平台判定口径（与 cardesk PlatformProfile 一致）：
     * - 低密度 (<=160dpi) 且长边 >=1800 → 820A
     * - 密度在 161..260 → E03
     * - 其余：长边 >=1800 → 820A，否则 E03
     */
    fun classify(densityDpi: Int, longestSide: Int): CarPlatform = when {
        densityDpi <= 160 && longestSide >= 1800 -> CarPlatform.E820A
        densityDpi in 161..260 -> CarPlatform.E03
        else -> if (longestSide >= 1800) CarPlatform.E820A else CarPlatform.E03
    }

    fun resolve(override: Int, densityDpi: Int, longestSide: Int): CarPlatform = when (override) {
        OVERRIDE_E03 -> CarPlatform.E03
        OVERRIDE_E820A -> CarPlatform.E820A
        else -> classify(densityDpi, longestSide)
    }

    fun gatewayPriority(platform: CarPlatform): List<String> = when (platform) {
        CarPlatform.E03 -> listOf("AdaptAPI", "ECarX", "CarLib", "Mock")
        CarPlatform.E820A -> listOf("AdaptAPI", "CarLib", "ECarX", "Mock")
    }

    fun androidName(sdkInt: Int): String = when (sdkInt) {
        28 -> "9"
        29 -> "10"
        else -> sdkInt.toString()
    }
}

data class PlatformInfo(
    val platform: CarPlatform,
    val overridden: Boolean,
    val densityDpi: Int,
    val screenWidth: Int,
    val screenHeight: Int,
    val sdkInt: Int,
    val abi: String,
    val platformSigned: Boolean,
    val systemUid: Boolean,
    val defaultLauncher: Boolean,
) {
    val designScale: Float get() = Design.scaleFor(screenWidth, screenHeight)
    val gatewayOrder: String get() = PlatformRules.gatewayPriority(platform).joinToString(" → ")
    val androidLabel: String get() = "Android ${PlatformRules.androidName(sdkInt)}"
}

/** 系统事实采集：只读取当前设备状态，不做策略决策。 */
object Platforms {
    fun probe(context: Context, override: Int): PlatformInfo {
        val metrics = DisplayMetrics()
        runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
        }.onFailure { metrics.setTo(context.resources.displayMetrics) }
        if (metrics.widthPixels == 0 || metrics.heightPixels == 0) {
            metrics.setTo(context.resources.displayMetrics)
        }
        val longest = maxOf(metrics.widthPixels, metrics.heightPixels)
        return PlatformInfo(
            platform = PlatformRules.resolve(override, metrics.densityDpi, longest),
            overridden = override == PlatformRules.OVERRIDE_E03 || override == PlatformRules.OVERRIDE_E820A,
            densityDpi = metrics.densityDpi,
            screenWidth = metrics.widthPixels,
            screenHeight = metrics.heightPixels,
            sdkInt = Build.VERSION.SDK_INT,
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            platformSigned = isPlatformSigned(context),
            systemUid = isSystemUid(context),
            defaultLauncher = isDefaultLauncher(context),
        )
    }

    fun isPlatformSigned(context: Context): Boolean = runCatching {
        context.packageManager.checkSignatures(context.packageName, "android") == PackageManager.SIGNATURE_MATCH
    }.getOrDefault(false)

    fun isSystemUid(context: Context): Boolean = runCatching {
        context.packageManager.getApplicationInfo(context.packageName, 0).uid == Process.SYSTEM_UID
    }.getOrDefault(false)

    fun isDefaultLauncher(context: Context): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        resolved?.activityInfo?.packageName == context.packageName
    }.getOrDefault(false)
}
