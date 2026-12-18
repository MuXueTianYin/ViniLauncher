import java.io.ByteArrayOutputStream
import java.security.KeyStore
import java.security.MessageDigest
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
// 密钥不入库；release / system 必须提供密钥，禁止回落 debug。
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
            storeFile = platformKeyFile
            storePassword = platformKeyPassword
            keyAlias = platformKeyAlias
            keyPassword = platformKeyPassword
        }
    }

    val appSigning = signingConfigs.getByName("platform")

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

    // release 目录默认文件名留给验签后的车机包。
    applicationVariants.all {
        val apkName = if (buildType.name == "release") "viniLauncher-普通版.apk" else "viniLauncher.apk"
        outputs.all {
            (this as? com.android.build.gradle.internal.api.BaseVariantOutputImpl)?.outputFileName = apkName
        }
    }
}

// 车机副本来自 system 变体（云端更新默认发布该版本）；验签通过后才在 release 目录单独交付。
val carApk = layout.buildDirectory.file("outputs/apk/release/viniLauncher.apk")
val requirePlatformKey = tasks.register("requirePlatformKey") {
    doLast {
        if (!hasPlatformKey) {
            carApk.get().asFile.delete()
            error("缺少 platform.jks，请设置 platformKeyDir 或 PLATFORM_KEY_DIR")
        }
    }
}
val carPackage = tasks.register("verifyCarPackage") {
    dependsOn("assembleSystem", "packageRelease")
    doLast {
        val dest = carApk.get().asFile
        dest.delete()
        val apk = layout.buildDirectory.file("outputs/apk/system/viniLauncher.apk").get().asFile
        val tools = android.sdkDirectory.resolve("build-tools/${android.buildToolsVersion}")
        val cert = KeyStore.getInstance(platformKeyFile, platformKeyPassword.toCharArray()).getCertificate(platformKeyAlias)
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
        val output = ByteArrayOutputStream()
        project.javaexec {
            classpath = files(tools.resolve("lib/apksigner.jar"))
            mainClass.set("com.android.apksigner.ApkSignerTool")
            args("verify", "--print-certs", apk.absolutePath)
            standardOutput = output
        }
        check(output.toString().contains("certificate SHA-256 digest: $digest")) { "system APK 与指定证书不匹配" }
        output.reset()
        project.exec {
            val aapt = if (System.getProperty("os.name").startsWith("Windows")) "aapt2.exe" else "aapt2"
            commandLine(tools.resolve(aapt), "dump", "xmltree", apk, "--file", "AndroidManifest.xml")
            standardOutput = output
        }
        val manifest = output.toString()
        listOf("android.uid.system", "android.permission.INJECT_EVENTS", "android.permission.INTERNAL_SYSTEM_WINDOW",
            "android.permission.ADD_TRUSTED_DISPLAY").forEach { check(it in manifest) { "system APK 缺少 $it" } }
        apk.copyTo(dest, overwrite = true)
        logger.lifecycle("车机版已验签：$dest，证书 SHA-256=$digest，请与目标固件核对")
    }
}
tasks.configureEach {
    if (name == "preReleaseBuild" || name == "preSystemBuild") dependsOn(requirePlatformKey)
    if (name == "assembleRelease") dependsOn(carPackage)
}

dependencies {
    // 运行时零第三方依赖（Android SDK + Kotlin stdlib）；JUnit 仅用于纯 Kotlin 策略/状态单测。
    testImplementation("junit:junit:4.13.2")
}
