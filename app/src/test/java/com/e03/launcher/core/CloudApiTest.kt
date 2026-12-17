package com.e03.launcher.core

import com.e03.launcher.core.cloud.CloudApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudApiTest {

    @Test
    fun parseAppsResponse_parsesBaseResponseAndSkipsInvalidRows() {
        val json = """
            {"code":200,"message":"ok","data":[
              {"id":"1","name":"高德地图车机版","packageName":"com.autonavi.amapauto","versionName":"8.1.0","versionCode":810,
               "iconUrl":"https://muxuetianyin.cn/icon/amap.png","description":"车机导航","category":"导航","sizeBytes":"104857600",
               "sha256":"abc","downloadUrl":"https://muxuetianyin.cn/launcher/apk/amap.apk"},
              {"id":"2","name":"缺下载地址","packageName":"com.example.bad","versionName":"1.0","versionCode":1,"downloadUrl":""}
            ]}
        """.trimIndent()
        val apps = CloudApi.parseAppsResponse(json)
        assertNotNull(apps)
        assertEquals(1, apps!!.size)
        val app = apps[0]
        assertEquals(1L, app.id)
        assertEquals("高德地图车机版", app.name)
        assertEquals("com.autonavi.amapauto", app.packageName)
        assertEquals("8.1.0", app.versionName)
        assertEquals(810, app.versionCode)
        assertEquals(104857600L, app.sizeBytes)
        assertEquals("https://muxuetianyin.cn/launcher/apk/amap.apk", app.downloadUrl)
    }

    @Test
    fun parseAppsResponse_rejectsErrorCodeAndBrokenJson() {
        assertNull(CloudApi.parseAppsResponse("""{"code":500,"message":"boom","data":null}"""))
        assertNull(CloudApi.parseAppsResponse("not-json"))
    }

    @Test
    fun parseUpdateResponse_parsesUpdateFields() {
        val json = """
            {"code":200,"message":"ok","data":{
              "hasUpdate":true,"latestVersionCode":25,"latestVersionName":"0.24.0","title":"云端服务上线",
              "changelog":"1. 云端应用\n2. 在线更新","downloadUrl":"https://muxuetianyin.cn/launcher/apk/e03.apk",
              "sizeBytes":4259717,"sha256":"deadbeef","forceUpdate":false,"publishedAt":"2026-12-17 09:00:00"
            }}
        """.trimIndent()
        val info = CloudApi.parseUpdateResponse(json)
        assertNotNull(info)
        assertTrue(info!!.hasUpdate)
        assertEquals(25, info.versionCode)
        assertEquals("0.24.0", info.versionName)
        assertEquals("云端服务上线", info.title)
        assertEquals("1. 云端应用\n2. 在线更新", info.changelog)
        assertEquals(4259717L, info.sizeBytes)
        assertFalse(info.forceUpdate)
    }

    @Test
    fun parseUpdateResponse_noUpdateAndError() {
        val noUpdate = CloudApi.parseUpdateResponse("""{"code":200,"data":{"hasUpdate":false,"latestVersionCode":25,"latestVersionName":"0.24.0"}}""")
        assertNotNull(noUpdate)
        assertFalse(noUpdate!!.hasUpdate)
        assertNull(CloudApi.parseUpdateResponse("""{"code":200,"data":null}"""))
        assertNull(CloudApi.parseUpdateResponse("""{"code":401,"message":"unauthorized"}"""))
    }

    @Test
    fun formatBytes_readableUnits() {
        assertEquals("0 B", CloudApi.formatBytes(0))
        assertEquals("512 B", CloudApi.formatBytes(512))
        assertEquals("1.5 KB", CloudApi.formatBytes(1536))
        assertEquals("5.0 MB", CloudApi.formatBytes(5L * 1024 * 1024))
        assertEquals("1.00 GB", CloudApi.formatBytes(1024L * 1024 * 1024))
    }
}
