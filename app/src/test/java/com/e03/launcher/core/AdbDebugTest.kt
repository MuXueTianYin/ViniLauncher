package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbDebugTest {

    private class FakeBackend(
        private val canManageUsb: Boolean = true,
        private val ignorePortDisable: Boolean = false,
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
            // 与真机一致：adb_enabled 关掉时系统会停 adbd，5555 随之断开
            if (key == AdbDebug.SETTING_ADB && value == "0") {
                opened = false
                adbd = "stopped"
            }
            return true
        }

        override fun componentState(): Int = component

        override fun writeComponentState(state: Int) {
            component = state
        }

        override fun readProperty(key: String): String = props[key].orEmpty()

        override fun writeProperty(key: String, value: String) {
            if (key == AdbDebug.PROP_CTL_RESTART && !ignorePortDisable) throw AdbException("ctl.restart denied")
            props[key] = value
            if (key == AdbDebug.PROP_CTL_RESTART) return
            // 与真机一致：端口不是 5555 时本机不再接受无线连接
            if (key == AdbDebug.PROP_SERVICE_PORT && value != AdbDebug.WIRELESS_PORT) {
                if (!ignorePortDisable) opened = false
            }
            if (key == AdbDebug.PROP_CTL_STOP && value == "adbd") {
                opened = false
                adbd = "stopped"
            }
        }

        override fun usbFunctions(): Long = functions

        override fun usbAdbFunction(): Long = AdbDebug.USB_FUNCTION_ADB_FALLBACK

        override fun requestUsb(functions: Long) {
            this.functions = functions
            val adbBit = (functions and AdbDebug.USB_FUNCTION_ADB_FALLBACK) != 0L
            opened = adbBit && props[AdbDebug.PROP_SERVICE_PORT] == AdbDebug.WIRELESS_PORT
            if (opened) adbd = "running"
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
        // 只开无线不改 USB 调试开关
        assertEquals(null, backend.settings[AdbDebug.SETTING_ADB])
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

    @Test
    fun usbSession_canEnableThenDisableWithoutPriorSnapshot() {
        val backend = FakeBackend(canManageUsb = true).apply {
            settings[AdbDebug.SETTING_DEV] = "0"
            settings[AdbDebug.SETTING_ADB] = "0"
            functions = 0L
        }
        val store = FakeStore()
        val controller = AdbController(backend, store, sleeper = {})
        val on = controller.enableUsbSession()
        assertTrue(on.title, on.ok)
        assertEquals("1", backend.settings[AdbDebug.SETTING_ADB])
        assertTrue((backend.functions and AdbDebug.USB_FUNCTION_ADB_FALLBACK) != 0L)

        val off = controller.disableUsbSession()
        assertTrue(off.title, off.ok)
        assertEquals("0", backend.settings[AdbDebug.SETTING_ADB])
        assertEquals(null, store.loadDebug())
    }

    @Test
    fun disableUsb_doesNotTouchWirelessPortOrUsbFunctions() {
        val backend = FakeBackend(canManageUsb = true).apply {
            settings[AdbDebug.SETTING_ADB] = "1"
            settings[AdbDebug.SETTING_DEV] = "1"
            props[AdbDebug.PROP_SERVICE_PORT] = AdbDebug.WIRELESS_PORT
            functions = AdbDebug.USB_FUNCTION_ADB_FALLBACK
            opened = true
        }
        val controller = AdbController(backend, FakeStore(), sleeper = {})
        val off = controller.disableUsbSession()
        assertTrue(off.title, off.ok)
        assertEquals("0", backend.settings[AdbDebug.SETTING_ADB])
        // 关 USB 不得把无线一起关掉：端口、USB 功能位与 5555 监听保持
        assertEquals(AdbDebug.WIRELESS_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertEquals(AdbDebug.USB_FUNCTION_ADB_FALLBACK, backend.functions)
        assertTrue(backend.opened)
    }

    @Test
    fun enableWirelessWithUsbDebugOff_keepsUsbSwitchOff() {
        val backend = FakeBackend(canManageUsb = true).apply {
            settings[AdbDebug.SETTING_ADB] = "0"
            settings[AdbDebug.SETTING_DEV] = "0"
            functions = 0L
        }
        val store = FakeStore()
        val controller = AdbController(backend, store, sleeper = {})
        val on = controller.enableWirelessSession()
        assertTrue(on.title, on.ok)
        assertEquals("0", backend.settings[AdbDebug.SETTING_ADB])
        assertEquals("0", backend.settings[AdbDebug.SETTING_DEV])
        assertEquals(AdbDebug.WIRELESS_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertTrue(backend.opened)
        assertEquals(null, store.loadDebug())
    }

    @Test
    fun enableWireless_whenAdbAlreadyOn_skipsRewritingDebugUnnecessarily() {
        val backend = FakeBackend(canManageUsb = true).apply {
            settings[AdbDebug.SETTING_ADB] = "1"
            settings[AdbDebug.SETTING_DEV] = "1"
            functions = 0L
        }
        val store = FakeStore()
        val controller = AdbController(backend, store, sleeper = {})
        val on = controller.enableWirelessSession()
        assertTrue(on.title, on.ok)
        assertEquals(AdbDebug.WIRELESS_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertTrue(backend.opened)
        // 已是 1 时不应再塞一份 debug 快照去耦合 USB 恢复
        assertEquals(null, store.loadDebug())
    }

    @Test
    fun wirelessSession_canForceDisableWithoutSnapshot() {
        val backend = FakeBackend(canManageUsb = true).apply {
            settings[AdbDebug.SETTING_ADB] = "1"
            settings[AdbDebug.SETTING_DEV] = "1"
            props[AdbDebug.PROP_SERVICE_PORT] = AdbDebug.WIRELESS_PORT
            opened = true
            adbd = "running"
        }
        val controller = AdbController(backend, FakeStore(), sleeper = {})
        val off = controller.disableWirelessSession()
        assertTrue(off.title, off.ok)
        // 抄 BridgeController：关无线写 -1，不是空串；且不改 USB 调试开关
        assertEquals(AdbDebug.WIRELESS_DISABLE_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertEquals("1", backend.settings[AdbDebug.SETTING_ADB])
        assertFalse(backend.opened)
    }

    @Test
    fun wirelessSession_forceDisableWhenPortAlreadyEmptyButListening() {
        // MuMu 常见：属性空但仍在听 5555；空串关不掉，必须 -1
        val backend = FakeBackend(canManageUsb = true).apply {
            settings[AdbDebug.SETTING_ADB] = "1"
            props[AdbDebug.PROP_SERVICE_PORT] = ""
            opened = true
        }
        val controller = AdbController(backend, FakeStore(), sleeper = {})
        val off = controller.disableWirelessSession()
        assertTrue(off.title, off.ok)
        assertEquals(AdbDebug.WIRELESS_DISABLE_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertFalse(backend.opened)
    }

    @Test
    fun wirelessSession_whenAdbdIgnoresDisablePort_stopsAdbd() {
        // 模拟器 adbd 只要有进程就仍监听 5555：属性关不掉时必须停服务
        val backend = FakeBackend(canManageUsb = true, ignorePortDisable = true).apply {
            settings[AdbDebug.SETTING_ADB] = "0"
            props[AdbDebug.PROP_SERVICE_PORT] = AdbDebug.WIRELESS_PORT
            opened = true
            adbd = "running"
        }
        val controller = AdbController(backend, FakeStore(), sleeper = {})
        val off = controller.disableWirelessSession()
        assertTrue(off.title, off.ok)
        assertEquals(AdbDebug.WIRELESS_DISABLE_PORT, backend.props[AdbDebug.PROP_SERVICE_PORT])
        assertEquals("adbd", backend.props[AdbDebug.PROP_CTL_STOP])
        assertEquals("stopped", backend.adbd)
        assertFalse(backend.opened)
        assertEquals("0", backend.settings[AdbDebug.SETTING_ADB])
    }

    @Test
    fun restoreWireless_toDisabledSnapshot_stopsAdbdWhenPortStaysListening() {
        val backend = FakeBackend(canManageUsb = true, ignorePortDisable = true).apply {
            props[AdbDebug.PROP_SERVICE_PORT] = AdbDebug.WIRELESS_DISABLE_PORT
            opened = true
            adbd = "running"
        }
        val store = FakeStore().apply { savePort(AdbPortSnapshot("-1", "")) }
        val controller = AdbController(backend, store, sleeper = {})
        val restored = controller.restoreWirelessSession()
        assertTrue(restored.title, restored.ok)
        assertEquals("adbd", backend.props[AdbDebug.PROP_CTL_STOP])
        assertFalse(backend.opened)
        assertEquals(null, store.loadPort())
    }
}
