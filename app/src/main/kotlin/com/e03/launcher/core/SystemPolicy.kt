package com.e03.launcher.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/** 系统栏/原车 Dock 策略：只管理 immersive.status / immersive.navigation 两段，保留其它策略。 */
object SystemPolicy {
    private const val KEY = "policy_control"
    private const val NAV = "immersive.navigation="
    private const val STATUS = "immersive.status="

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
        if (same(current(context), target)) return true
        val direct = runCatching {
            Settings.Global.putString(context.contentResolver, KEY, target)
            true
        }.getOrDefault(false)
        if (!direct) {
            runCatching {
                Runtime.getRuntime().exec(arrayOf("settings", "put", "global", KEY, target)).waitFor()
            }
        }
        return same(current(context), target)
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
