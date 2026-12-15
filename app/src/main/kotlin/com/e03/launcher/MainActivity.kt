package com.e03.launcher

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.e03.launcher.core.ImagePicker
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.VideoPicker
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.key.HomeKeyRuntime
import com.e03.launcher.core.key.KeyRuntime
import com.e03.launcher.core.live.WeatherBridge
import com.e03.launcher.service.LauncherBackendService
import com.e03.launcher.ui.LauncherView

/** 唯一 Activity：承载 LauncherView，处理沉浸全屏、返回键、HOME 重新拉起与后台服务拉起。 */
class MainActivity : Activity() {
    private companion object {
        const val REQ_LOCATION = 1001
        const val REQ_WALLPAPER = 0x5101
        const val REQ_WALLPAPER_NIGHT = 0x5104
        const val REQ_VIDEO_WALLPAPER = 0x5102
        const val REQ_VIDEO_WALLPAPER_NIGHT = 0x5103
    }

    private var launcher: LauncherView? = null
    private var serviceStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        val view = LauncherView(this)
        launcher = view
        setContentView(view)
        val needed = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT <= 28 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), REQ_LOCATION)
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        launcher?.onResume()
        if (!serviceStarted) {
            serviceStarted = true
            runCatching { startForegroundService(Intent(this, LauncherBackendService::class.java)) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            val locGranted = permissions.indexOf(Manifest.permission.ACCESS_COARSE_LOCATION)
                .let { it >= 0 && grantResults.getOrNull(it) == PackageManager.PERMISSION_GRANTED }
            if (locGranted) WeatherBridge.refresh(this)
        }
    }

    /** 打开系统相册/文档选择器选静态壁纸（三层降级：策略链 → 应用内图片库）。 */
    fun startWallpaperImport(night: Boolean = false) {
        val reqCode = if (night) REQ_WALLPAPER_NIGHT else REQ_WALLPAPER
        val strategies = ImagePicker.strategies()
        for (strategy in strategies) {
            val intent = ImagePicker.buildIntent(strategy)
            val resolved = runCatching { packageManager.resolveActivity(intent, 0) }.getOrNull()
            if (resolved == null) {
                Logx.d(LogTags.SETTING, "静态壁纸：图片选择器不可用，换下一个", "strategy" to strategy.describe())
                continue
            }
            val ok = runCatching { startActivityForResult(intent, reqCode) }.isSuccess
            if (ok) {
                Logx.i(
                    LogTags.SETTING,
                    "静态壁纸：已拉起系统图片选择器",
                    "night" to night,
                    "strategy" to strategy.describe(),
                )
                return
            }
        }
        Logx.w(LogTags.SETTING, "静态壁纸：车机没有系统图片选择器，改用应用内列表", "tried" to strategies.size)
        toast("车机没有系统图片选择器，已打开图片库")
        launcher?.openLibraryPicker(video = false, night = night)
    }

    /** 打开系统选择器选视频壁纸（三层降级：策略链 → 应用内视频库）。 */
    fun startVideoWallpaperImport(night: Boolean = false) {
        val strategies = VideoPicker.strategies()
        for (strategy in strategies) {
            val intent = VideoPicker.buildIntent(strategy)
            val resolved = runCatching { packageManager.resolveActivity(intent, 0) }.getOrNull()
            if (resolved == null) {
                Logx.d(LogTags.SETTING, "视频壁纸：选择器不可用，换下一个", "strategy" to strategy.describe())
                continue
            }
            val ok = runCatching {
                startActivityForResult(intent, if (night) REQ_VIDEO_WALLPAPER_NIGHT else REQ_VIDEO_WALLPAPER)
            }.isSuccess
            if (ok) {
                Logx.i(LogTags.SETTING, "视频壁纸：已拉起系统选择器", "strategy" to strategy.describe())
                return
            }
        }
        Logx.w(LogTags.SETTING, "视频壁纸：车机没有可用的视频选择器，改用应用内视频库", "tried" to strategies.size)
        toast("车机没有视频选择器，已打开视频库")
        launcher?.openLibraryPicker(video = true, night = night)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_WALLPAPER || requestCode == REQ_WALLPAPER_NIGHT) {
            val night = requestCode == REQ_WALLPAPER_NIGHT
            val uri = if (resultCode == RESULT_OK) ImagePicker.extractUri(data) else null
            Logx.i(
                LogTags.SETTING,
                "静态壁纸：收到选图结果",
                "night" to night,
                "resultCode" to resultCode,
                "uri" to (uri?.toString() ?: "null"),
            )
            if (resultCode == RESULT_OK && uri == null) toast("没取到图片文件，请重新选择")
            launcher?.onWallpaperPicked(uri, night)
            return
        }
        if (requestCode == REQ_VIDEO_WALLPAPER || requestCode == REQ_VIDEO_WALLPAPER_NIGHT) {
            val night = requestCode == REQ_VIDEO_WALLPAPER_NIGHT
            val uri = if (resultCode == RESULT_OK) VideoPicker.extractUri(data) else null
            Logx.i(
                LogTags.SETTING,
                "视频壁纸：收到选视频结果",
                "night" to night,
                "resultCode" to resultCode,
                "uri" to (uri?.toString() ?: "null"),
            )
            if (resultCode == RESULT_OK && uri == null) toast("没取到视频文件，请重新选择")
            launcher?.onVideoWallpaperPicked(uri, night)
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 屏幕尺寸 / 密度变化（如 wm density）后立即重新采集平台信息
        hideSystemUi()
        launcher?.onResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            when (HomeKeyRuntime.onHomeIntent(Prefs(this))) {
                HomeKeyRuntime.Action.SHOW_RECENTS -> launcher?.showRecentsFromHome()
                else -> launcher?.onHomeIntent()
            }
        } else {
            launcher?.onHomeIntent()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
            if (KeyRuntime.onKeyEvent(this, event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 不调 super：返回键只做「关浮层 / 回场景页」，不结束桌面
        launcher?.onBack()
    }

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }
}
