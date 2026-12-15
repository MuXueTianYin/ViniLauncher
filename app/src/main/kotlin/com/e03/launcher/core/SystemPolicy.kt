package com.e03.launcher.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/** 系统栏/原车 Dock 策略：只管理 immersive.status / immersive.navigation 两段，保留其它策略。 */
object SystemPolicy {
    private const val KEY = "policy_control"
    private const val NAV = "immersive.navigation="
    private const val STATUS = "immersive.status="

    /** StatusBarManager.disable 的隐藏状态栏标志（与 cardesk 实车口径一致）。 */
    private const val DISABLE_STATUS_FLAGS = 0x00000008 or 0x00000004

    @Volatile
    private var lastStatusDisable = -1

    fun build(current: String?, hideStatus: Boolean, hideDock: Boolean): String {
        val parts = (current ?: "").split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" && !it.startsWith(NAV) && !it.startsWith(STATUS) }
            .toMutableList()
        if (hideDock) parts.add("${NAV}*")
        if (hideStatus) parts.add("${STATUS}*")
        return if (parts.isEmpty()) "null" else parts.joinToString(":")
    }

    fun current(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, KEY) }.getOrNull() ?: "null"

    fun apply(context: Context, hideStatus: Boolean, hideDock: Boolean): Boolean {
        val granted = runCatching {
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) return false
        val target = build(current(context), hideStatus, hideDock)
        if (same(current(context), target)) {
            applyStatusBarDisable(context, hideStatus)
            return true
        }
        val direct = runCatching {
            Settings.Global.putString(context.contentResolver, KEY, target)
            true
        }.getOrDefault(false)
        if (!direct) {
            runCatching {
                Runtime.getRuntime().exec(arrayOf("settings", "put", "global", KEY, target)).waitFor()
            }
        }
        applyStatusBarDisable(context, hideStatus)
        return same(current(context), target)
    }

    /** 反射 StatusBarManager.disable 强制隐藏 / 恢复系统状态栏（隐藏状态栏的另一条通路）。 */
    private fun applyStatusBarDisable(context: Context, hide: Boolean): Boolean {
        val flags = if (hide) DISABLE_STATUS_FLAGS else 0
        if (lastStatusDisable == flags) return true
        val ok = runCatching {
            val service = context.getSystemService("statusbar") ?: return@runCatching false
            val method = service.javaClass.getMethod("disable", Int::class.javaPrimitiveType)
            method.isAccessible = true
            method.invoke(service, flags)
            true
        }.getOrElse {
            Logx.w(LogTags.SYS, "隐藏原车状态栏失败：StatusBarManager.disable 异常", "flags" to flags, "reason" to it.message)
            false
        }
        if (ok) {
            lastStatusDisable = flags
            Logx.i(LogTags.SYS, "系统状态栏策略已应用", "flags" to flags)
        }
        return ok
    }

    fun canWrite(context: Context): Boolean = runCatching {
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    private fun same(a: String?, b: String?): Boolean = normalize(a) == normalize(b)

    private fun normalize(value: String?): String {
        val parts = (value ?: "").split(':').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }
        return if (parts.isEmpty()) "null" else parts.sorted().joinToString(":")
    }
}
