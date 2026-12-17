package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppManagerTest {
    private fun app(pkg: String, label: String, system: Boolean = false, enabled: Boolean = true) = ManagedApp(
        pkg = pkg,
        label = label,
        uid = if (system) 1000 else 10050,
        versionName = "1.0",
        versionCode = 1L,
        isSystem = system,
        enabled = enabled,
        launchable = true,
        apkSize = 1024L,
        icon = null,
    )

    private val sample = listOf(
        app("com.bilibili.bilithings", "哔哩哔哩"),
        app("com.netease.cloudmusic.iot", "网易云音乐", enabled = false),
        app("com.android.settings", "设置", system = true),
    )

    @Test
    fun filterApps_categories() {
        assertEquals(3, AppManager.filterApps(sample, AppManager.Filter.ALL, "").size)
        assertEquals(
            listOf("com.bilibili.bilithings", "com.netease.cloudmusic.iot"),
            AppManager.filterApps(sample, AppManager.Filter.USER, "").map { it.pkg },
        )
        assertEquals(listOf("com.android.settings"), AppManager.filterApps(sample, AppManager.Filter.SYSTEM, "").map { it.pkg })
        assertEquals(listOf("com.netease.cloudmusic.iot"), AppManager.filterApps(sample, AppManager.Filter.DISABLED, "").map { it.pkg })
    }

    @Test
    fun filterApps_queryMatchesLabelOrPackageIgnoreCase() {
        assertEquals(listOf("com.bilibili.bilithings"), AppManager.filterApps(sample, AppManager.Filter.ALL, "哔哩").map { it.pkg })
        assertEquals(listOf("com.android.settings"), AppManager.filterApps(sample, AppManager.Filter.ALL, "ANDROID").map { it.pkg })
        assertEquals(0, AppManager.filterApps(sample, AppManager.Filter.USER, "设置").size)
    }

    @Test
    fun uninstallSucceeded_usesStatusAndFallsBackToPackageGone() {
        assertTrue(AppManager.uninstallSucceeded(0, stillInstalled = false))
        assertTrue(AppManager.uninstallSucceeded(1, stillInstalled = false))
        assertEquals(false, AppManager.uninstallSucceeded(1, stillInstalled = true))
    }
}
