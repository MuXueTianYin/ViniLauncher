package com.e03.launcher

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.key.HomeKeyRuntime
import com.e03.launcher.core.key.KeyRuntime
import com.e03.launcher.core.live.WeatherBridge
import com.e03.launcher.service.LauncherBackendService
import com.e03.launcher.ui.LauncherView

/** 唯一 Activity：承载 LauncherView，处理沉浸全屏、返回键、HOME 重新拉起与后台服务拉起。 */
class MainActivity : Activity() {
    private companion object {
        const val REQ_LOCATION = 1001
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
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQ_LOCATION)
        }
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
        if (requestCode == REQ_LOCATION && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            WeatherBridge.refresh(this)
        }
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
