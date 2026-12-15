package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentTasksTest {
    private fun raw(id: Int, pkg: String) = RecentTasks.Raw(id, pkg, null)

    @Test
    fun dedupe_filtersSelfAndBlank() {
        val out = RecentTasks.dedupe(
            listOf(raw(3, "com.example.notes"), raw(2, "com.e03.launcher"), raw(1, " ")),
            "com.e03.launcher",
            12,
        )
        assertEquals(listOf("com.example.notes"), out.map { it.pkg })
    }

    @Test
    fun dedupe_keepsMostRecentPerPackage() {
        // 输入按最近优先：同包只保留第一条（最近）任务
        val out = RecentTasks.dedupe(
            listOf(raw(9, "com.a"), raw(8, "com.b"), raw(7, "com.a"), raw(6, "com.b")),
            "self",
            12,
        )
        assertEquals(listOf(9, 8), out.map { it.taskId })
    }

    @Test
    fun dedupe_respectsMax() {
        val out = RecentTasks.dedupe((1..20).map { raw(it, "pkg$it") }, "self", 12)
        assertEquals(12, out.size)
        assertEquals(1, out.first().taskId)
        assertTrue(out.none { it.pkg == "self" })
    }
}
