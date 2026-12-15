import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val versionProps = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val appVersionCode = versionProps.getProperty("versionCode").trim().toInt()
val appVersionName = versionProps.getProperty("versionName").trim()

// 平台签名密钥：-PplatformKeyDir > 环境变量 PLATFORM_KEY_DIR > 仓库根 platform-key/platform.jks。
// 密钥不入库；找不到时 release / system 回落 debug 签名并告警（仅够模拟器验证）。
val platformKeyDir = (project.findProperty("platformKeyDir") as String?)?.trim().orEmpty()
    .ifEmpty { (System.getenv("PLATFORM_KEY_DIR") ?: "").trim() }
val platformKeyFile = if (platformKeyDir.isNotEmpty()) {
    rootProject.file(platformKeyDir).toPath().resolve("platform.jks").toFile()
} else {
    rootProject.file("platform-key/platform.jks")
}
val platformKeyAlias = (project.findProperty("platformKeyAlias") as String?) ?: "platform"
val platformKeyPassword = (project.findProperty("platformKeyPassword") as String?) ?: "platform"
val hasPlatformKey = platformKeyFile.exists()

android {
    namespace = "com.e03.launcher"
    // 与原车既有构建口径一致：compileSdk / targetSdk 固定 29。
    // targetSdk 29 同时是 hidden API 档位口径，后续反射车机私有 SDK 时 targetSdk 30+ 会被拦。
    compileSdk = 29

    defaultConfig {
        applicationId = "com.e03.launcher"
        minSdk = 28
        targetSdk = 29
        versionCode = appVersionCode
        versionName = appVersionName
    }

    compileOptions {
        // compileSdk 29 要求 Java 8 源码/字节码。
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    signingConfigs {
        create("platform") {
            if (hasPlatformKey) {
                storeFile = platformKeyFile
                storePassword = platformKeyPassword
                keyAlias = platformKeyAlias
                keyPassword = platformKeyPassword
            }
        }
    }

    val appSigning = if (hasPlatformKey) {
        signingConfigs.getByName("platform")
    } else {
        signingConfigs.getByName("debug")
    }

    buildTypes {
        debug {
            // 模拟器 / 普通调试固定 debug 签名
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = appSigning
        }
        create("system") {
            // 与 release 同口径；src/system/AndroidManifest.xml 附加 sharedUserId=android.uid.system。
            // 只有以平台签名安装到车机后才会拿到 uid 1000。
            initWith(getByName("release"))
            signingConfig = appSigning
            versionNameSuffix = "-system"
        }
    }

    lint {
        // targetSdk 29 按车机口径固定，不走 Play 分发，关闭 release / system 的 lintVital 阻断。
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

if (!hasPlatformKey) {
    val wantsDeviceBuild = gradle.startParameter.taskNames.any {
        val name = it.lowercase()
        name.contains("system") || name.contains("release")
    }
    if (wantsDeviceBuild) {
        logger.warn("[e03] 未找到平台签名密钥 $platformKeyFile，system/release 回落 debug 签名（仅限模拟器验证）")
    }
}

dependencies {
    // 运行时零第三方依赖（Android SDK + Kotlin stdlib）；JUnit 仅用于纯 Kotlin 策略/状态单测。
    testImplementation("junit:junit:4.13.2")
}
