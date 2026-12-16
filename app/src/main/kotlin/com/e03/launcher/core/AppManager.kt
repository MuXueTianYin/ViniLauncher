package com.e03.launcher.core

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 应用管理列表条目（含禁用/系统等状态）。 */
data class ManagedApp(
    val pkg: String,
    val label: String,
    val uid: Int,
    val versionName: String,
    val versionCode: Long,
    val isSystem: Boolean,
    val enabled: Boolean,
    val launchable: Boolean,
    val apkSize: Long,
    val icon: Drawable?,
)

/** 开机广播接收器条目（自启动管理）。 */
data class BootReceiverItem(
    val pkg: String,
    val label: String,
    val component: ComponentName,
    val isSystem: Boolean,
    val enabled: Boolean,
    val icon: Drawable?,
)

/**
 * 应用管理与自启动管理核心（参考应用管家公签版能力，按需裁剪）：
 * - 列表 / 筛选纯逻辑可直接 JVM 单测；
 * - 启停、禁用/启用、卸载、清数据、清缓存、提取 APK 走 PackageManager / 系统服务；
 * - 开机自启动 = 查询监听 BOOT_COMPLETED 的接收器并切换组件启用状态。
 * 需要 system 包（平台签名 + uid 1000）才能操作其它应用；普通包失败时返回 false 由 UI 提示。
 */
object AppManager {
    enum class Filter(val label: String) {
        ALL("全部"),
        USER("个人"),
        SYSTEM("系统"),
        DISABLED("已禁用"),
    }

    private const val ACTION_UNINSTALL_RESULT = "com.e03.launcher.action.APP_UNINSTALL_RESULT"

    /** 核心/关键应用保护：禁止卸载/禁用/清数据，避免车机无法开机或桌面不可用。 */
    private val CRITICAL_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.bluetooth",
        "com.android.shell",
        "com.android.documentsui",
        "com.android.packageinstaller",
        "com.android.externalstorage",
        "com.android.providers.settings",
        "com.android.server.telecom",
        "com.android.networkstack",
    )

    fun listApps(context: Context): List<ManagedApp> {
        val pm = context.packageManager
        val infos = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        return infos.mapNotNull { info ->
            val pkg = info.packageName ?: return@mapNotNull null
            val pkgInfo = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
            val setting = runCatching { pm.getApplicationEnabledSetting(pkg) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val enabled = info.enabled && setting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED &&
                setting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER &&
                setting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
            val label = runCatching { info.loadLabel(pm).toString() }.getOrNull().orEmpty().ifBlank { pkg }
            val versionCode = if (Build.VERSION.SDK_INT >= 28) {
                pkgInfo?.longVersionCode ?: 0L
            } else {
                @Suppress("DEPRECATION")
                (pkgInfo?.versionCode ?: 0).toLong()
            }
            ManagedApp(
                pkg = pkg,
                label = label,
                uid = info.uid,
                versionName = pkgInfo?.versionName.orEmpty(),
                versionCode = versionCode,
                isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                enabled = enabled,
                launchable = launchable,
                apkSize = runCatching { File(info.sourceDir ?: "").length() }.getOrDefault(0L),
                icon = runCatching { info.loadIcon(pm) }.getOrNull(),
            )
        }.sortedBy { it.label.lowercase() }
    }

    /** 纯逻辑筛选：供 AppManagerPage 与 JVM 单测共用。 */
    fun filterApps(apps: List<ManagedApp>, filter: Filter, query: String): List<ManagedApp> {
        val q = query.trim()
        return apps.filter { app ->
            val filterOk = when (filter) {
                Filter.ALL -> true
                Filter.USER -> !app.isSystem
                Filter.SYSTEM -> app.isSystem
                Filter.DISABLED -> !app.enabled
            }
            filterOk && (q.isEmpty() || app.label.contains(q, ignoreCase = true) || app.pkg.contains(q, ignoreCase = true))
        }
    }

    fun isProtected(context: Context, pkg: String): Boolean {
        if (pkg == context.packageName) return true
        if (pkg in CRITICAL_PACKAGES) return true
        val home = runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved?.activityInfo?.packageName
        }.getOrNull()
        return !home.isNullOrBlank() && home == pkg && home != context.packageName
    }

    /** 系统优化目标应用状态：null=未安装，true=已启用，false=已禁用（供环境优化页使用）。 */
    fun packageEnabledState(context: Context, pkg: String): Boolean? {
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return null
        val setting = runCatching { pm.getApplicationEnabledSetting(pkg) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        return when (setting) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> info.enabled
        }
    }

    fun launch(context: Context, pkg: String): Boolean {
        val intent = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull() ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun forceStop(context: Context, pkg: String): Boolean {
        val direct = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching false
            val method = am.javaClass.methods.firstOrNull {
                it.name == "forceStopPackage" && it.parameterTypes.isNotEmpty() &&
                    it.parameterTypes[0] == String::class.java
            } ?: return@runCatching false
            if (method.parameterTypes.size == 1) {
                method.invoke(am, pkg)
            } else {
                method.invoke(am, pkg, 0)
            }
            true
        }.getOrDefault(false)
        if (direct) return true
        return runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("am", "force-stop", pkg))
            p.waitFor() == 0
        }.getOrDefault(false)
    }

    fun setEnabled(context: Context, pkg: String, enabled: Boolean): Boolean {
        val pm = context.packageManager
        val ok = runCatching {
            val state = if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            }
            pm.setApplicationEnabledSetting(pkg, state, 0)
            true
        }.getOrDefault(false)
        if (!ok) return false
        val actual = runCatching { pm.getApplicationEnabledSetting(pkg) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val nowEnabled = actual == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            actual == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        return nowEnabled == enabled
    }

    fun clearData(context: Context, pkg: String): Boolean {
        if (callWithPackageDataObserver("clearApplicationUserData", pkg)) {
            Logx.i(LogTags.SYS, "应用管理：清除数据完成", "pkg" to pkg)
            return true
        }
        val shell = runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("pm", "clear", "--user", "0", pkg))
            p.waitFor() == 0
        }.getOrDefault(false)
        Logx.i(LogTags.SYS, "应用管理：清除数据回退 pm clear", "pkg" to pkg, "ok" to shell)
        return shell
    }

    fun clearCache(context: Context, pkg: String): Boolean {
        val ok = callWithPackageDataObserver("deleteApplicationCacheFiles", pkg)
        Logx.i(LogTags.SYS, "应用管理：清除缓存", "pkg" to pkg, "ok" to ok)
        return ok
    }

    fun uninstall(context: Context, pkg: String, onDone: (Boolean) -> Unit): Boolean {
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val status = intent?.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    ?: PackageInstaller.STATUS_FAILURE
                runCatching { app.unregisterReceiver(this) }
                Logx.i(LogTags.SYS, "应用管理：卸载结果", "pkg" to pkg, "status" to status)
                onDone(status == PackageInstaller.STATUS_SUCCESS)
            }
        }
        return runCatching {
            app.registerReceiver(receiver, IntentFilter(ACTION_UNINSTALL_RESULT))
            val flags = PendingIntentFlags.immutableUpdate()
            val pending = android.app.PendingIntent.getBroadcast(
                app,
                pkg.hashCode(),
                Intent(ACTION_UNINSTALL_RESULT).setPackage(app.packageName),
                flags,
            )
            app.packageManager.packageInstaller.uninstall(pkg, pending.intentSender)
            true
        }.onFailure {
            runCatching { app.unregisterReceiver(receiver) }
            Logx.w(LogTags.SYS, "应用管理：发起卸载失败", "pkg" to pkg, "err" to it)
        }.getOrDefault(false)
    }

    /** 提取已安装 APK：Android 10+ 写 MediaStore Downloads/E03Backup，失败回退应用外部下载目录。 */
    fun extractApk(context: Context, app: ManagedApp): String? {
        val src = runCatching {
            val info = context.packageManager.getApplicationInfo(app.pkg, 0)
            File(info.sourceDir ?: return@runCatching null)
        }.getOrNull() ?: return null
        if (!src.exists()) return null
        val safe = "${app.label}_${app.versionName}_${app.pkg}"
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .replace(Regex("_+"), "_")
            .take(100) + ".apk"
        if (Build.VERSION.SDK_INT >= 29) {
            val saved = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safe)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/E03Backup")
                }
                val uri: Uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                } ?: return@runCatching null
                "Download/E03Backup/$safe"
            }.getOrNull()
            if (saved != null) {
                Logx.i(LogTags.SYS, "应用管理：提取 APK", "pkg" to app.pkg, "path" to saved)
                return saved
            }
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(context.filesDir, "apk")
        val dst = File(dir, safe)
        return runCatching {
            dir.mkdirs()
            src.inputStream().use { input -> dst.outputStream().use { input.copyTo(it) } }
            Logx.i(LogTags.SYS, "应用管理：提取 APK", "pkg" to app.pkg, "path" to dst.absolutePath)
            dst.absolutePath
        }.getOrNull()
    }

    fun listBootReceivers(context: Context, includeSystem: Boolean): List<BootReceiverItem> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_BOOT_COMPLETED)
        val resolved = runCatching {
            pm.queryBroadcastReceivers(intent, PackageManager.MATCH_DISABLED_COMPONENTS)
        }.getOrDefault(emptyList())
        return resolved.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            val pkg = ai.packageName ?: return@mapNotNull null
            val appInfo = ai.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem && !includeSystem) return@mapNotNull null
            val cn = ComponentName(pkg, ai.name)
            val setting = runCatching { pm.getComponentEnabledSetting(cn) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val compEnabled = when (setting) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> ai.enabled && appInfo.enabled
                else -> false
            }
            val appSetting = runCatching { pm.getApplicationEnabledSetting(pkg) }
                .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val appEnabled = appInfo.enabled && appSetting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED &&
                appSetting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER &&
                appSetting != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrNull().orEmpty().ifBlank { pkg }
            BootReceiverItem(
                pkg = pkg,
                label = label,
                component = cn,
                isSystem = isSystem,
                enabled = compEnabled && appEnabled,
                icon = runCatching { appInfo.loadIcon(pm) }.getOrNull(),
            )
        }.distinctBy { it.component.flattenToString() }
            .sortedWith(compareBy({ it.label.lowercase() }, { it.component.className }))
    }

    fun setBootReceiverEnabled(context: Context, component: ComponentName, enabled: Boolean): Boolean {
        val state = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        val ok = runCatching {
            context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            true
        }.getOrDefault(false)
        Logx.i(
            LogTags.SYS,
            "自启动管理：切换接收器",
            "component" to component.flattenToShortString(),
            "enabled" to enabled,
            "ok" to ok,
        )
        return ok
    }

    // ------------------------------------------------------------------ 内部工具

    private fun packageManagerService(): Any? {
        val viaThread = runCatching {
            Class.forName("android.app.ActivityThread").getMethod("getPackageManager").invoke(null)
        }.getOrNull()
        if (viaThread != null) return viaThread
        return runCatching {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "package") as? android.os.IBinder ?: return@runCatching null
            Class.forName("android.content.pm.IPackageManager\$Stub")
                .getMethod("asInterface", android.os.IBinder::class.java)
                .invoke(null, binder)
        }.getOrNull()
    }

    /** 反射调用 IPackageManager 清数据/清缓存类接口（IPackageDataObserver 动态代理）。 */
    private fun callWithPackageDataObserver(methodPrefix: String, pkg: String): Boolean {
        val ipm = packageManagerService() ?: return false
        val obsClass = runCatching { Class.forName("android.content.pm.IPackageDataObserver") }.getOrNull()
            ?: return false
        val latch = CountDownLatch(1)
        var success = false
        val proxy = Proxy.newProxyInstance(obsClass.classLoader, arrayOf(obsClass)) { _, method, args ->
            if (method.name == "onRemoveCompleted") {
                success = args?.getOrNull(1) as? Boolean ?: false
                latch.countDown()
            }
            null
        }
        val methods = ipm.javaClass.methods.filter {
            it.name.startsWith(methodPrefix) && it.parameterTypes.any { t -> t == obsClass }
        }
        val method = methods.firstOrNull { m ->
            m.parameterTypes.any { it == Int::class.javaPrimitiveType }
        } ?: methods.firstOrNull() ?: return false
        val args = Array<Any?>(method.parameterTypes.size) { index ->
            when (val t = method.parameterTypes[index]) {
                String::class.java -> pkg
                obsClass -> proxy
                Int::class.javaPrimitiveType -> 0
                Boolean::class.javaPrimitiveType -> false
                else -> null
            }
        }
        val invoked = runCatching { method.invoke(ipm, *args); true }.getOrDefault(false)
        if (!invoked) return false
        if (!latch.await(4000, TimeUnit.MILLISECONDS)) return true
        return success
    }

    private object PendingIntentFlags {
        fun immutableUpdate(): Int =
            if (Build.VERSION.SDK_INT >= 23) {
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            } else {
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
            }
    }
}
