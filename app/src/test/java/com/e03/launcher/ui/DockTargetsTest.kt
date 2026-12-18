package com.e03.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DockTargetsTest {
    @Test fun singleScreenKeepsHomeWithoutQueryingTasks() {
        assertEquals(setOf(0), dockTargets(true, 0, emptySet(), setOf(0)) { error("不应查询任务") })
    }

    @Test fun onlyTabsWithAppsAreAddedAndVirtualDisplayIsExcluded() {
        val targets = dockTargets(true, 0, setOf(2, 3, 11), setOf(0)) { setOf(12, 3, 2) }
        assertEquals(setOf(0, 2, 3), targets)
    }

    @Test fun switchingBetweenKnownTabsDoesNotQueryOrReplaceWindows() {
        val mounted = setOf(0, 2, 3)
        assertEquals(mounted, dockTargets(true, 0, setOf(2, 3), mounted) { error("不应查询任务") })
    }

    @Test fun emptyTaskSnapshotKeepsExistingTabsButRemovedDisplaysAreReleased() {
        val targets = dockTargets(true, 0, setOf(2, 11), setOf(0, 2, 3)) { emptySet() }
        assertEquals(setOf(0, 2), targets)
    }

    @Test fun disablingPersistentDockReleasesEveryScreen() {
        assertEquals(emptySet<Int>(), dockTargets(false, 0, setOf(2), setOf(0, 2)) { error("不应查询任务") })
    }
}
