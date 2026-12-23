package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceLedgerTest {
    @Test fun addDeleteRoundTripJson_andKmSinceLatest() {
        val l = ServiceLedger()
        val r1 = ServiceRecord(
            id = 1L, at = 1_000L, odometerKm = 50_000,
            items = listOf("机油机滤", "空调滤芯"), costYuan = 680.0, note = "4S",
        )
        val r2 = ServiceRecord(
            id = 2L, at = 2_000L, odometerKm = 55_000,
            items = listOf("轮胎换位"), costYuan = 0.0,
        )
        l.add(r1)
        l.add(r2)
        assertEquals(2, l.records.size)
        assertEquals(55_000, l.latest()?.odometerKm)
        assertEquals(2_000, l.kmSinceLatest(57_000))
        assertNull(l.kmSinceLatest(null))
        assertTrue(l.delete(1L))
        assertEquals(1, l.records.size)

        val json = l.toJson()
        val loaded = ServiceLedger.fromJson(json)
        assertEquals(1, loaded.records.size)
        assertEquals(listOf("轮胎换位"), loaded.latest()?.items)
        assertEquals(55_000, loaded.latest()?.odometerKm)
    }

    @Test fun presetsNonEmpty_andEmptyItemsSkippedOnLoad() {
        assertTrue(ServiceLedger.PRESETS.size >= 10)
        val junk = """{"records":[{"id":1,"at":1,"odo":100,"items":[],"cost":0,"note":""},{"id":2,"at":2,"odo":200,"items":["火花塞"],"cost":100,"note":""}]}"""
        val l = ServiceLedger.fromJson(junk)
        assertEquals(1, l.records.size)
        assertEquals("火花塞", l.latest()?.items?.single())
    }

    @Test fun trimKeepsNewest() {
        val l = ServiceLedger()
        for (i in 1..(ServiceLedger.MAX_RECORDS + 5)) {
            l.add(ServiceRecord(id = i.toLong(), at = i * 10L, odometerKm = i * 1000, items = listOf("常规保养包")))
        }
        assertEquals(ServiceLedger.MAX_RECORDS, l.records.size)
        assertEquals(ServiceLedger.MAX_RECORDS + 5L, l.latest()?.id)
    }
}
