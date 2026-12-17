package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskStateTest {

    // ---------------------------------------------------------------- 空调：温度

    @Test
    fun climate_adjustTemp_driverOnlyWithoutSync() {
        val start = ClimateState()
        val next = start.adjustTemp(driver = true, delta = ClimateState.TEMP_STEP)
        assertEquals(24.0f, next.driverTemp, 0.0001f)
        assertEquals(23.5f, next.passengerTemp, 0.0001f)
    }

    @Test
    fun climate_adjustTemp_clampsToRange() {
        var state = ClimateState()
        repeat(40) { state = state.adjustTemp(driver = true, delta = ClimateState.TEMP_STEP) }
        assertEquals(ClimateState.TEMP_MAX, state.driverTemp, 0.0001f)
        repeat(80) { state = state.adjustTemp(driver = true, delta = -ClimateState.TEMP_STEP) }
        assertEquals(ClimateState.TEMP_MIN, state.driverTemp, 0.0001f)
    }

    @Test
    fun climate_syncMovesBothSides() {
        val state = ClimateState().toggleSync()
        assertTrue(state.sync)
        val next = state.adjustTemp(driver = true, delta = -0.5f)
        assertEquals(23.0f, next.driverTemp, 0.0001f)
        assertEquals(23.0f, next.passengerTemp, 0.0001f)
        val next2 = next.adjustTemp(driver = false, delta = 0.5f)
        assertEquals(23.5f, next2.driverTemp, 0.0001f)
        assertEquals(23.5f, next2.passengerTemp, 0.0001f)
    }

    @Test
    fun climate_syncAlignsPassengerToDriverWhenEnabled() {
        // 主驾先调到 24.5，副驾仍为 23.5；开启 SYNC 后副驾立即对齐主驾
        val skewed = ClimateState().adjustTemp(driver = true, delta = 1.0f)
        assertEquals(24.5f, skewed.driverTemp, 0.0001f)
        assertEquals(23.5f, skewed.passengerTemp, 0.0001f)
        val synced = skewed.toggleSync()
        assertTrue(synced.sync)
        assertEquals(24.5f, synced.driverTemp, 0.0001f)
        assertEquals(24.5f, synced.passengerTemp, 0.0001f)
        val adjusted = synced.adjustTemp(driver = true, delta = 0.5f)
        assertEquals(25.0f, adjusted.driverTemp, 0.0001f)
        assertEquals(25.0f, adjusted.passengerTemp, 0.0001f)
        // 关闭 SYNC 后再调主驾，副驾不再跟随
        val unsynced = adjusted.toggleSync().adjustTemp(driver = true, delta = 1.0f)
        assertFalse(unsynced.sync)
        assertEquals(26.0f, unsynced.driverTemp, 0.0001f)
        assertEquals(25.0f, unsynced.passengerTemp, 0.0001f)
        // 关闭 SYNC（sync=false）时副驾 +0.5 不影响主驾
        val passengerOnly = adjusted.toggleSync().adjustTemp(driver = false, delta = 0.5f)
        assertEquals(25.0f, passengerOnly.driverTemp, 0.0001f)
        assertEquals(25.5f, passengerOnly.passengerTemp, 0.0001f)
    }

    @Test
    fun climate_powerOffIgnoresEverything() {
        val off = ClimateState().togglePower()
        assertFalse(off.power)
        assertSame(off, off.adjustTemp(true, 0.5f))
        assertSame(off, off.setFan(5))
        assertSame(off, off.toggleAc())
        assertSame(off, off.toggleAuto())
        assertSame(off, off.cycleDriverHeat())
        assertSame(off, off.cycleDriverVent())
        assertSame(off, off.cyclePassengerHeat())
        assertTrue(off.togglePower().power)
    }

    @Test
    fun climate_fanClamped() {
        val state = ClimateState()
        assertEquals(1, state.setFan(0).fan)
        assertEquals(7, state.setFan(99).fan)
        assertEquals(5, state.setFan(5).fan)
    }

    // ---------------------------------------------------------------- 空调：座椅

    @Test
    fun seat_driverHeatCyclesZeroToOneTwoThreeZero() {
        var state = ClimateState()
        val seen = mutableListOf<Int>()
        repeat(4) {
            state = state.cycleDriverHeat()
            seen.add(state.driverHeat)
        }
        assertEquals(listOf(1, 2, 3, 0), seen)
    }

    @Test
    fun seat_driverHeatAndVentAreMutuallyExclusive() {
        // 加热非 0 时开通风 → 通风生效、加热归 0
        val heat = ClimateState().cycleDriverHeat().cycleDriverHeat()
        assertEquals(2, heat.driverHeat)
        val vent = heat.cycleDriverVent()
        assertEquals(1, vent.driverVent)
        assertEquals(0, vent.driverHeat)
        // 通风非 0 时开加热 → 加热生效、通风归 0
        val backToHeat = vent.cycleDriverHeat()
        assertEquals(1, backToHeat.driverHeat)
        assertEquals(0, backToHeat.driverVent)
        // 关到 0 不影响另一项（已经是 0）
        val zeroVent = ClimateState().cycleDriverVent()
        val ventOff = zeroVent.cycleDriverVent().cycleDriverVent().cycleDriverVent()
        assertEquals(0, ventOff.driverVent)
    }

    @Test
    fun seat_passengerHeatIndependent() {
        val state = ClimateState().toggleSync().cyclePassengerHeat()
        assertEquals(1, state.passengerHeat)
        assertEquals(0, state.driverHeat)
        assertEquals(0, state.driverVent)
        val adjusted = state.adjustTemp(driver = true, delta = 1.0f)
        assertEquals(1, adjusted.passengerHeat)
    }

    // ---------------------------------------------------------------- 媒体

    @Test
    fun media_tickAdvancesOnlyWhilePlaying() {
        val m = MediaState(tracks = MockData.tracks, playing = true, positionMs = 0L)
        val played = m.advance(1000L)
        assertEquals(1000L, played.positionMs)
        val paused = played.togglePlay().advance(5000L)
        assertFalse(paused.playing)
        assertEquals(1000L, paused.positionMs)
        assertEquals(0L, m.advance(-1000L).positionMs)
    }

    @Test
    fun media_advancePastDurationWrapsToNextTrack() {
        val tracks = MockData.tracks
        val almostDone = MediaState(tracks = tracks, index = 0, playing = true, positionMs = tracks[0].durationMs - 100L)
        val wrapped = almostDone.advance(1000L)
        assertEquals(1, wrapped.index)
        assertEquals(0L, wrapped.positionMs)
        assertTrue(wrapped.playing)
        // 最后一首播完回到第一首
        val last = MediaState(tracks = tracks, index = tracks.lastIndex, playing = true, positionMs = tracks.last().durationMs)
        val back = last.advance(1L)
        assertEquals(0, back.index)
        assertEquals(0L, back.positionMs)
    }

    @Test
    fun media_nextAndPrevWrapAround() {
        val base = MediaState(tracks = MockData.tracks, index = 0, playing = true, positionMs = 5000L)
        assertEquals(1, base.next().index)
        assertEquals(0L, base.next().positionMs)
        val fromZero = base.prev()
        assertEquals(MockData.tracks.lastIndex, fromZero.index)
        assertEquals(0L, fromZero.positionMs)
    }

    @Test
    fun media_togglePlayFlipsState() {
        val started = MediaState(tracks = MockData.tracks, playing = true)
        assertFalse(started.togglePlay().playing)
        assertTrue(started.togglePlay().togglePlay().playing)
    }

    // ---------------------------------------------------------------- 模拟数据与总状态

    @Test
    fun mockData_hasTwelveAppsAndThreeTracks() {
        assertEquals(12, MockData.apps.size)
        assertEquals(12, MockData.apps.map { it.name }.toSet().size)
        assertEquals(listOf("Lawnchair", "相机", "浏览器", "图库"), MockData.apps.take(4).map { it.name })
        assertEquals(3, MockData.tracks.size)
        assertEquals("同花顺", MockData.tracks[0].title)
        assertEquals("林倛玉", MockData.tracks[0].artist)
        assertEquals(236_000L, MockData.tracks[0].durationMs)
        assertTrue(MockData.tracks[0].mainLine.isNotEmpty())
        assertEquals(58_000L, MockData.media.positionMs)
        assertEquals("广州市", WeatherState().city)
        assertEquals(19, WeatherState().tempC)
        assertEquals(null, VehicleState().rangeKm)
        assertEquals(null, VehicleState().fuelPct)
        assertEquals(listOf(240, 240, 238, 235), VehicleState().tiresKpa)
    }

    @Test
    fun deskState_delegatesMediaActionsAndTick() {
        val desk = DeskState()
        // 桌面默认是「未连接播放器」空态，不再自带模拟曲目
        assertFalse(desk.media.hasTrack)
        assertEquals(0L, desk.media.positionMs)
        desk.media = MediaState(tracks = MockData.tracks, playing = true, positionMs = 58_000L)
        val before = desk.media.positionMs
        desk.tick(1000L)
        assertEquals(before + 1000L, desk.media.positionMs)
        val idx = desk.media.index
        desk.nextTrack()
        assertEquals((idx + 1) % 3, desk.media.index)
        desk.prevTrack()
        assertEquals(idx, desk.media.index)
        desk.togglePlay()
        assertFalse(desk.media.playing)
    }

    @Test
    fun mediaIdle_hasNoTrackAndDoesNotAdvance() {
        val idle = MediaState.IDLE
        assertFalse(idle.hasTrack)
        assertFalse(idle.real)
        assertEquals("未连接播放器", idle.source)
        assertEquals(0L, idle.advance(5000L).positionMs)
    }

    @Test
    fun climate_defaults() {
        val cl = ClimateState()
        assertTrue(cl.power)
        assertEquals(23.5f, cl.driverTemp, 0.0001f)
        assertEquals(23.5f, cl.passengerTemp, 0.0001f)
        assertEquals(3, cl.fan)
        assertTrue(cl.ac)
        assertFalse(cl.auto)
        assertFalse(cl.recirc)
        assertFalse(cl.sync)
        assertEquals(0, cl.driverHeat)
        assertEquals(0, cl.driverVent)
        assertEquals(0, cl.passengerHeat)
        assertFalse(cl.defrostFront)
        assertFalse(cl.defrostRear)
    }
}
