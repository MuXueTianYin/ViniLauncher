package com.e03.launcher

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.e03.launcher.core.ImagePicker
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.TaskScheduler
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.key.HomeKeyRuntime
import com.e03.launcher.core.key.KeyRuntime
import com.e03.launcher.core.live.WeatherBridge
import com.e03.launcher.service.LauncherBackendService
import com.e03.launcher.ui.LauncherView
import com.e03.launcher.ui.pages.WallpaperPickerPage

/** 唯一 Activity：承载 LauncherView，处理沉浸全屏、返回键、HOME 重新拉起与后台服务拉起。 */
class MainActivity : Activity() {
    companion object {
        const val EXTRA_OPEN_SPLIT = "open_split"
        private const val REQ_LOCATION = 1001
        private const val REQ_PERMISSION_GUIDE = 1002
        private const val REQ_WALLPAPER = 0x5101
        private const val REQ_WALLPAPER_NIGHT = 0x5104

        /** 与系统 HOME 同形的显式 Intent：进入/复用唯一 home 任务，避免出现重复桌面任务与 MuMu 标签。 */
        fun homeIntent(context: Context, openSplit: Boolean = false): Intent =
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setClass(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .also { if (openSplit) it.putExtra(EXTRA_OPEN_SPLIT, true) }
    }

    private var launcher: LauncherView? = null
    private var serviceStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!normalizeLaunchTask()) return
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        val view = LauncherView(this)
        launcher = view
        setContentView(view)
        if (intent.action == TaskScheduler.ACTION_OPEN_SPLIT || intent.getBooleanExtra(EXTRA_OPEN_SPLIT, false)) view.openSplit()
        val needed = neededRuntimePermissions()
        if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), REQ_LOCATION)
    }

    /**
     * 桌面只保留一个 HOME 任务：
     * - 非 HOME 方式启动（LAUNCHER / 显式组件 / 自动任务）先转入 HOME 任务并结束当前标准任务；
     * - HOME 启动时清理同包遗留的其它任务（旧版本或外部启动留下的重复实例）。
     * 返回 false 表示当前实例已结束，不再创建界面。
     */
    private fun normalizeLaunchTask(): Boolean {
        if (!intent.hasCategory(Intent.CATEGORY_HOME)) {
            val openSplit = intent.action == TaskScheduler.ACTION_OPEN_SPLIT || intent.getBooleanExtra(EXTRA_OPEN_SPLIT, false)
            val ok = runCatching { startActivity(homeIntent(this, openSplit)); true }.getOrDefault(false)
            if (ok) {
                Logx.i(LogTags.SYS, "桌面任务归一化：转入 HOME 任务", "action" to intent.action, "taskId" to taskId)
                finishAndRemoveTask()
                return false
            }
            Logx.w(LogTags.SYS, "桌面任务归一化失败，继续当前任务", "taskId" to taskId)
        } else {
            collapseDuplicateTasks()
        }
        return true
    }

    private fun collapseDuplicateTasks() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val mine = taskId
        val pkg = packageName
        val tasks = runCatching { am.appTasks }.getOrDefault(emptyList())
        for (t in tasks) {
            val info = runCatching { t.taskInfo }.getOrNull() ?: continue
            val ours = info.baseActivity?.packageName == pkg || info.topActivity?.packageName == pkg
            if (!ours || info.taskId == mine || info.taskId <= 0) continue
            val ok = runCatching { t.finishAndRemoveTask(); true }.getOrDefault(false)
            Logx.i(LogTags.SYS, "桌面重复任务清理", "taskId" to info.taskId, "ok" to ok)
        }
    }

    private fun neededRuntimePermissions(): List<String> {
        val needed = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT <= 28 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT <= 32 &&
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return needed
    }

    /** 权限自检「一键申请/去申请」调用：合并弹出定位/存储运行时权限；无事可做返回 false。 */
    fun requestRuntimePermissionsForGuide(): Boolean {
        val needed = neededRuntimePermissions()
        if (needed.isEmpty()) return false
        requestPermissions(needed.toTypedArray(), REQ_PERMISSION_GUIDE)
        return true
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

    override fun onPause() {
        super.onPause()
        launcher?.onLauncherPaused()
    }

    override fun onStop() {
        super.onStop()
        launcher?.onLauncherStopped()
    }

    override fun onDestroy() {
        launcher?.onLauncherDestroyed()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION || requestCode == REQ_PERMISSION_GUIDE) {
            val locGranted = permissions.indexOf(Manifest.permission.ACCESS_COARSE_LOCATION)
                .let { it >= 0 && grantResults.getOrNull(it) == PackageManager.PERMISSION_GRANTED }
            if (locGranted) WeatherBridge.refresh(this)
            if (requestCode == REQ_PERMISSION_GUIDE) launcher?.onPermissionGuideResult()
        }
    }

    /** 静态壁纸导入：应用内文件选择器（嘟嘟桌面同款：规格提示 + 目录浏览 + 缩略图/文件大小）。 */
    fun startWallpaperImport(night: Boolean = false) {
        Logx.i(LogTags.SETTING, "静态壁纸：打开应用内文件选择器", "night" to night)
        launcher?.openWallpaperFilePicker(WallpaperPickerPage.Kind.IMAGE, night)
    }

    /** 视频壁纸导入：与静态壁纸共用应用内文件选择器（嘟嘟规格：≤2560×1440@60帧、MP4、<500MB）。 */
    fun startVideoWallpaperImport(night: Boolean = false) {
        Logx.i(LogTags.SETTING, "视频壁纸：打开应用内文件选择器", "night" to night)
        launcher?.openWallpaperFilePicker(WallpaperPickerPage.Kind.VIDEO, night)
    }

    /** GIF 动图壁纸导入：共用应用内文件选择器（嘟嘟规格：GIF ≤5MB）。 */
    fun startGifWallpaperImport(night: Boolean = false) {
        Logx.i(LogTags.SETTING, "动图壁纸：打开应用内文件选择器", "night" to night)
        launcher?.openWallpaperFilePicker(WallpaperPickerPage.Kind.GIF, night)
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
        val display = runCatching {
            (getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
        val real = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        runCatching { display?.getRealMetrics(real) }
        Logx.i(
            LogTags.SYS, "主屏配置变化",
            "orientation" to newConfig.orientation,
            "screenDp" to "${newConfig.screenWidthDp}x${newConfig.screenHeightDp}",
            "smallestWidthDp" to newConfig.smallestScreenWidthDp,
            "densityDpi" to newConfig.densityDpi,
            "rotation" to (display?.rotation ?: -1),
            "real" to "${real.widthPixels}x${real.heightPixels}",
            "density" to real.densityDpi,
        )
        // 屏幕尺寸 / 密度变化（如 wm density）后立即重新采集平台信息
        hideSystemUi()
        launcher?.refreshPlatform()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) collapseDuplicateTasks()
        if (intent.action == TaskScheduler.ACTION_OPEN_SPLIT || intent.getBooleanExtra(EXTRA_OPEN_SPLIT, false)) {
            launcher?.openSplit()
        } else if (intent.hasCategory(Intent.CATEGORY_HOME)) {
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
