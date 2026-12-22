package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class TripLedgerTest {
    @Test fun startsOnMove_finishesAfterUnready30s_andCoolsDown90s() {
        val l = TripLedger()
        val t0 = 1_000_000L
        assertFalse(l.onSnapshot(TripSignals(odometerKm = 1000, speedKmh = 0), t0))
        assertEquals(0L, l.activeStartAt)
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 1003, speedKmh = 20), t0 + 1000))
        assertEquals(t0 + 1000, l.activeStartAt)
        assertEquals(1003, l.activeStartOdo)
        for (i in 1..6) {
            l.onSnapshot(TripSignals(odometerKm = 1003 + i, speedKmh = 60), t0 + 1000 + i * 60_000L)
        }
        val unreadyAt = t0 + 362_000L
        l.onSnapshot(TripSignals(odometerKm = 1009, ready = false), unreadyAt)
        assertEquals(unreadyAt, l.activeUnreadyAt)
        l.onSnapshot(TripSignals(odometerKm = 1009, ready = false), unreadyAt + 29_000L)
        assertEquals(t0 + 1000, l.activeStartAt)
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 1009, ready = false), unreadyAt + 30_000L))
        assertEquals(0L, l.activeStartAt)
        val trip = l.trips.single()
        assertEquals(t0 + 1000, trip.id)
        assertEquals(t0 + 1000, trip.startAt)
        assertEquals(unreadyAt, trip.endAt)
        assertEquals(6.0, trip.km, 1e-9)
        assertEquals(6, trip.minutes)
        assertEquals(60.0, trip.avgSpeedKmh, 1e-9)
        assertEquals(0.45, trip.fuelLiters, 1e-9)
        assertEquals(7.5, trip.avgFuelL100, 1e-9)
        assertEquals(TripLedger.DEFAULT_PRICE * 0.45, trip.costYuan, 1e-9)
        assertEquals(unreadyAt + 30_000L, l.lastFinishAt)
        assertNull(l.currentTrip(unreadyAt + 30_000L))

        val finishAt = unreadyAt + 30_000L
        assertFalse(l.onSnapshot(TripSignals(odometerKm = 1010, speedKmh = 30), finishAt + 10_000L))
        assertFalse(l.onSnapshot(TripSignals(odometerKm = 1010, speedKmh = 30), finishAt + 89_999L))
        assertEquals(0L, l.activeStartAt)
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 1010, speedKmh = 30), finishAt + 90_000L))
        assertEquals(finishAt + 90_000L, l.activeStartAt)
        assertEquals(1010, l.activeStartOdo)

        // 不足 0.1km 不记账
        val tinyStart = finishAt + 90_000L
        l.onSnapshot(TripSignals(odometerKm = 1010, ready = false), tinyStart + 1000L)
        l.onSnapshot(TripSignals(odometerKm = 1010, ready = false), tinyStart + 31_000L)
        assertEquals(0L, l.activeStartAt)
        assertEquals(1, l.trips.size)
        assertEquals(tinyStart + 31_000L, l.lastFinishAt)
    }

    @Test fun idleTenMinutes_finishesAtLastMove_andCountsIdleFuel() {
        val l = TripLedger()
        val t0 = 2_000_000L
        l.onSnapshot(TripSignals(odometerKm = 5000, speedKmh = 0), t0)
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 5000, speedKmh = 40), t0 + 1000L))
        val mv1 = t0 + 61_000L
        val mv2 = t0 + 121_000L
        l.onSnapshot(TripSignals(odometerKm = 5001, speedKmh = 20), mv1)
        l.onSnapshot(TripSignals(odometerKm = 5002, speedKmh = 20), mv2)
        l.onSnapshot(TripSignals(odometerKm = 5002, speedKmh = 0), mv2 + 599_000L)
        assertEquals(t0 + 1000L, l.activeStartAt)
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 5002, speedKmh = 0), mv2 + 600_000L))
        assertEquals(0L, l.activeStartAt)
        val trip = l.trips.single()
        assertEquals(mv2, trip.endAt)
        assertEquals(2.0, trip.km, 1e-9)
        assertEquals(2, trip.minutes)
        val idleFuel = 2 / 60.0 * TripLedger.IDLE_LPH
        assertEquals(idleFuel, trip.fuelLiters, 1e-9)
        assertEquals(idleFuel / 2.0 * 100.0, trip.avgFuelL100, 1e-9)
        assertEquals(60.0, trip.avgSpeedKmh, 1e-9)
    }

    @Test fun prefersTripFuelAndCarDuration() {
        val l = TripLedger()
        val t0 = 2_500_000L
        l.onSnapshot(TripSignals(odometerKm = 2000, tripKm = 10.0, tripFuelConsumption = 0.5, tripDurationMs = 0.0, fuelLiters = 40f), t0)
        assertTrue(
            l.onSnapshot(
                TripSignals(odometerKm = 2001, speedKmh = 30, tripKm = 10.2, tripFuelConsumption = 0.6, tripDurationMs = 60_000.0, fuelLiters = 39.8f),
                t0 + 1000L,
            ),
        )
        l.onSnapshot(
            TripSignals(odometerKm = 2002, tripKm = 12.0, tripFuelConsumption = 1.0, tripDurationMs = 120_000.0, fuelLiters = 39.5f),
            t0 + 61_000L,
        )
        l.onSnapshot(TripSignals(odometerKm = 2002, ready = false, fuelLiters = 39.5f), t0 + 62_000L)
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 2002, ready = false, fuelLiters = 39.5f), t0 + 92_000L))
        val trip = l.trips.single()
        assertEquals(t0 + 62_000L, trip.endAt)
        assertEquals(1.8, trip.km, 1e-9)
        assertEquals(1, trip.minutes)
        assertEquals(0.4, trip.fuelLiters, 1e-9)
        assertEquals(0.4 / 1.8 * 100.0, trip.avgFuelL100, 1e-9)
        assertEquals(108.0, trip.avgSpeedKmh, 1e-9)
        assertEquals(TripLedger.DEFAULT_PRICE * 0.4, trip.costYuan, 1e-9)
    }

    @Test fun discrepancyRules_takeLongerKmAndCarMinutes_useFuelLevel() {
        val l = TripLedger()
        val t0 = 3_000_000L
        l.onSnapshot(TripSignals(odometerKm = 3000, tripKm = 0.0, fuelLiters = 45f), t0)
        val start = t0 + 1000L
        assertTrue(
            l.onSnapshot(
                TripSignals(odometerKm = 3000, speedKmh = 50, tripKm = 0.0, tripDurationMs = 60_000.0, fuelLiters = 45f),
                start,
            ),
        )
        val unreadyAt = start + 600_000L
        l.onSnapshot(
            TripSignals(odometerKm = 3012, tripKm = 2.0, tripDurationMs = 300_000.0, fuelLiters = 43.9f, ready = false),
            unreadyAt,
        )
        assertTrue(l.onSnapshot(TripSignals(odometerKm = 3012, ready = false, fuelLiters = 43.9f), unreadyAt + 30_000L))
        val trip = l.trips.single()
        assertEquals(12.0, trip.km, 1e-9)
        assertEquals(4, trip.minutes)
        assertEquals(start + 4 * 60_000L, trip.endAt)
        assertEquals(1.1, trip.fuelLiters, 1e-4)
        assertEquals(180.0, trip.avgSpeedKmh, 1e-9)
        assertEquals(1.1 / 12.0 * 100.0, trip.avgFuelL100, 1e-4)
    }

    @Test fun jsonRoundTrip_activeTripAndCorruptTolerance() {
        val l = TripLedger()
        l.trips.add(TripRecord(101L, 1_700_000_000_000L, 1_700_000_600_000L, 6.0, 6, 60.0, 0.45, 7.5, 3.834))
        l.addFuel(FuelRecord(201L, 1_700_000_000_000L, 12846, 45.5, 7.88, 358.54, "95", "加满"))
        l.addFuel(FuelRecord(202L, 1_700_100_000_000L, null, 20.0, 7.9, 158.0, "92", ""))
        val t0 = 1_700_200_000_000L
        l.onSnapshot(TripSignals(odometerKm = 9000, speedKmh = 0, fuelLiters = 30f), t0)
        l.onSnapshot(TripSignals(odometerKm = 9002, speedKmh = 25, fuelLiters = 29.8f), t0 + 1000L)
        val json = l.toJson()
        val r = TripLedger.fromJson(json)
        assertEquals(l.trips, r.trips)
        assertEquals(l.fuels, r.fuels)
        assertEquals(2, r.fuels.size)
        assertNull(r.fuels[1].odometerKm)
        assertEquals("92", r.fuels[1].grade)
        assertEquals("加满", r.fuels[0].note)
        assertEquals(l.activeStartAt, r.activeStartAt)
        assertEquals(l.activeLastMoveAt, r.activeLastMoveAt)
        assertEquals(l.activeStartOdo, r.activeStartOdo)
        assertEquals(29.8f, r.activeStartFuel!!, 0.0001f)
        assertEquals(l.lastOdo, r.lastOdo)
        assertEquals(l.lastSaveAt, r.lastSaveAt)
        // 新行程油价取最近加油记录（202 → 7.9），不再写死 DEFAULT_PRICE
        assertEquals(7.9, r.activePrice95, 0.0)
        assertEquals(json, r.toJson())
        for (bad in listOf(null, "", "not json", "[1,2]", "{\"trips\":\"x\"}")) {
            val e = TripLedger.fromJson(bad)
            assertTrue(e.trips.isEmpty() && e.fuels.isEmpty())
            assertEquals(0L, e.activeStartAt)
            assertEquals(-1, e.lastOdo)
        }
    }

    @Test fun monthSummary_sorting_deleteAndClearScopes() {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        fun at(s: String) = fmt.parse(s)!!.time
        val nov = at("2026-11-15 10:00")
        val dec = at("2026-12-10 08:00")
        val dec2 = at("2026-12-12 09:00")
        val l = TripLedger()
        l.trips.add(TripRecord(1L, nov, nov + 1_200_000L, 10.0, 20, 30.0, 1.0, 10.0, 8.52))
        l.trips.add(TripRecord(2L, dec, dec + 1_800_000L, 20.0, 30, 40.0, 1.5, 7.5, 12.0))
        l.trips.add(TripRecord(3L, dec2, dec2 + 600_000L, 5.0, 10, 30.0, 0.5, 10.0, 4.26))
        val s = l.monthSummary("2026-12")
        assertEquals("2026-12", s.monthKey)
        assertEquals(2, s.count)
        assertEquals(25.0, s.km, 1e-9)
        assertEquals(40, s.minutes)
        assertEquals(2.0, s.fuelLiters, 1e-9)
        assertEquals(16.26, s.costYuan, 1e-9)
        assertEquals(8.0, s.avgFuelL100, 1e-9)
        assertEquals(16.26 / 25.0, s.avgCostPerKm, 1e-9)
        assertEquals(37.5, s.avgSpeedKmh, 1e-9)
        val empty = l.monthSummary("2026-01")
        assertEquals(0, empty.count)
        assertEquals(0.0, empty.avgFuelL100, 0.0)
        assertEquals(0.0, empty.avgSpeedKmh, 0.0)
        assertEquals(listOf(3L, 2L, 1L), l.allTrips().map { it.id })
        assertEquals(listOf(3L, 2L), l.recentTrips(2).map { it.id })

        l.addFuel(FuelRecord(11L, nov, 5000, 30.0, 8.0, 240.0, "95", ""))
        l.addFuel(FuelRecord(12L, dec, 5100, 20.0, 8.5, 170.0, "95", "a"))
        l.addFuel(FuelRecord(13L, dec2, null, 10.0, 9.0, 90.0, "98", "b"))
        assertEquals(listOf(13L, 12L, 11L), l.allFuels().map { it.id })
        val decFuel = l.monthFuelSummary("2026-12")
        assertEquals(2, decFuel.first)
        assertEquals(30.0, decFuel.second, 1e-9)
        assertEquals(260.0, decFuel.third, 1e-9)

        assertTrue(l.deleteTrip(3L))
        assertFalse(l.deleteTrip(3L))
        assertTrue(l.deleteFuel(12L))
        assertFalse(l.deleteFuel(12L))
        assertEquals(1, l.monthSummary("2026-12").count)

        val tActive = dec2 + 3_600_000L
        l.onSnapshot(TripSignals(odometerKm = 8000), tActive)
        l.onSnapshot(TripSignals(odometerKm = 8001, speedKmh = 20), tActive + 1000L)
        assertEquals(tActive + 1000L, l.activeStartAt)
        assertTrue(l.activeInScope("2026-12"))
        assertFalse(l.activeInScope("2026-11"))
        assertTrue(l.activeInScope(null))
        assertEquals(1, l.clearTrips("2026-11", tActive + 2000L))
        assertEquals(tActive + 1000L, l.activeStartAt)
        assertEquals(0L, l.lastFinishAt)
        val activeStart = l.activeStartAt
        assertEquals(1, l.clearTrips("2026-12", tActive + 5000L))
        assertEquals(0L, l.activeStartAt)
        assertEquals(tActive + 5000L, l.lastFinishAt)
        assertTrue(activeStart > 0L)
        assertEquals(0, l.clearTrips(null, tActive + 6000L))
        assertTrue(l.trips.isEmpty())

        assertEquals(1, l.clearFuels("2026-11"))
        assertEquals(1, l.clearFuels("2026-12"))
        assertEquals(0, l.clearFuels(null))
        assertTrue(l.fuels.isEmpty())
    }

    @Test fun fuelCapAndLiveTripPreview() {
        val l = TripLedger()
        for (i in 1..205) l.addFuel(FuelRecord(i.toLong(), 1_700_000_000_000L + i, null, 1.0, 8.0, 8.0))
        assertEquals(TripLedger.MAX_FUELS, l.fuels.size)
        assertEquals(6L, l.fuels.first().id)
        assertEquals(205L, l.fuels.last().id)

        val t0 = 4_000_000L
        l.onSnapshot(TripSignals(odometerKm = 1000), t0)
        l.onSnapshot(TripSignals(odometerKm = 1002, speedKmh = 20), t0 + 1000L)
        l.onSnapshot(TripSignals(odometerKm = 1005, speedKmh = 20), t0 + 121_000L)
        assertEquals(5.0, l.activeDistanceKm(1007), 1e-9)
        val cur = l.currentTrip(t0 + 246_000L)!!
        assertEquals(t0 + 1000L, cur.id)
        assertEquals(3.0, cur.km, 1e-9)
        assertEquals(4, cur.minutes)
        // 最近加油价 8.0；无小计油耗时按 DEFAULT_AVG_FUEL 估算
        val fuel = 3.0 * TripLedger.DEFAULT_AVG_FUEL / 100.0
        assertEquals(fuel, cur.fuelLiters, 1e-9)
        assertEquals(8.0 * fuel, cur.costYuan, 1e-9)
        assertNull(TripLedger().currentTrip())
    }
}
