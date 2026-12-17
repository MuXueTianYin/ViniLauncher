package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbDebugTest {

    private class FakeBackend(
        private val canManageUsb: Boolean = true,
    ) : AdbBackend {
        val settings = mutableMapOf<String, String?>()
        val props = mutableMapOf<String, String>()
        var component = AdbDebug.COMPONENT_STATE_DEFAULT
        var functions = 0L
        var adbd = ""
        var opened = false

        override fun readSetting(key: String): String? = settings[key]

        override fun writeSetting(key: String, value: String?): Boolean {
            settings[key] = value
            return true
        }

        override fun componentState(): Int = component

        override fun writeComponentState(state: Int) {
            component = state
        }

        override fun readProperty(key: String): String = props[key].orEmpty()

        override fun writeProperty(key: String, value: String) {
            if (key == AdbDebug.PROP_CTL_RESTART) throw AdbException("ctl.restart denied")
            props[key] = value
        }

        override fun usbFunctions(): Long = functions

        override fun usbAdbFunction(): Long = AdbDebug.USB_FUNCTION_ADB_FALLBACK

        override fun requestUsb(functions: Long) {
            this.functions = functions
            val adbBit = (functions and AdbDebug.USB_FUNCTION_ADB_FALLBACK) != 0L
            if (adbBit && props[AdbDebug.PROP_SERVICE_PORT] == AdbDebug.WIRELESS_PORT) {
                adbd = "running"
                opened = true
            } else if (!adbBit) {
                opened = false
            }
        }

        override fun portOpen(): Boolean = opened

        override fun canManageUsb(): Boolean = canManageUsb
    }

    private class FakeStore : AdbSnapshotStore {
        private var debug: AdbDebugSnapshot? = null
        private var port: AdbPortSnapshot? = null
        private var usb: AdbUsbSnapshot? = null

        override fun loadDebug(): AdbDebugSnapshot? = debug
        override fun saveDebug(snapshot: AdbDebugSnapshot) { debug = snapshot }
        override fun clearDebug() { debug = null }
        override fun loadPort(): AdbPortSnapshot? = port
        override fun savePort(snapshot: AdbPortSnapshot) { port = snapshot }
        override fun clearPort() { port = null }
        override fun loadUsb(): AdbUsbSnapshot? = usb
        override fun saveUsb(snapshot: AdbUsbSnapshot) { usb = snapshot }
        override fun clearUsb() { usb = null }
    }

    @Test
    fun connectCommand_formatsLanIpAndSkipsPlaceholders() {
        assertEquals("adb connect 10.0.2.15:5555", AdbDiagnostics.connectCommand("10.0.2.15"))
        assertEquals("adb connect 192.168.1.8:6666", AdbDiagnostics.connectCommand("192.168.1.8", "6666"))
        assertEquals("adb connect 10.0.2.15:5555", AdbDiagnostics.connectCommand(" 10.0.2.15 ", ""))
        assertEquals("", AdbDiagnostics.connectCommand("<未连接局域网>"))
        assertEquals("", AdbDiagnostics.connectCommand(""))
    }

    @Test
    fun wirelessSession_succeedsWhenUsbKickStartsAdbd() {
        val backend = FakeBackend(canManageUsb = true)
        val controller = AdbController(backend, FakeStore(), sleeper = {})
        val outcome = controller.enableWirelessSession()
        assertTrue(outcome.title, outcome.ok)
        assertEquals("1", backend.settings[AdbDebug.SETTING_ADB])
        assertEquals(AdbDebug.WIRELESS_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertTrue(backend.opened)
    }

    @Test
    fun wirelessSession_reportsFailureWhenPortNeverListens() {
        val backend = FakeBackend(canManageUsb = false)
        val store = FakeStore()
        val controller = AdbController(backend, store, sleeper = {})
        val outcome = controller.enableWirelessSession()
        assertFalse(outcome.ok)
        assertEquals("无线端口开启失败", outcome.title)
        assertEquals("", backend.props[AdbDebug.PROP_SERVICE_PORT].orEmpty())
        assertEquals(null, store.loadPort())
    }
}
