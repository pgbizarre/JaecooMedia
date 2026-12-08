import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.Copy
import org.gradle.internal.os.OperatingSystem
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.compose.compiler)
}

group = "com.jaecoo.studio"
version = "1.0.0"

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.json:json:20240303")
}

val generatedBundledDir = layout.buildDirectory.dir("generated-bundled")

val prepareBundledAssets = tasks.register("prepareBundledAssets") {
    outputs.dir(generatedBundledDir)
    doLast {
        val outRoot = generatedBundledDir.get().asFile
        val bundled = File(outRoot, "bundled").apply { mkdirs() }

        // 1) Copy latest JaecooMedia & JaecooInstaller APKs if present in root/apk
        val apkDir = rootProject.file("apk")
        val latestMedia = apkDir.listFiles { _, n -> n.startsWith("JaecooMedia-") && n.endsWith(".apk") }
            ?.maxByOrNull { it.lastModified() }
        if (latestMedia != null) {
            latestMedia.copyTo(File(bundled, "jaecoo-media.apk"), overwrite = true)
        }
        val latestInstaller = apkDir.listFiles { _, n -> n.startsWith("JaecooInstaller-") && n.endsWith(".apk") }
            ?.maxByOrNull { it.lastModified() }
        if (latestInstaller != null) {
            latestInstaller.copyTo(File(bundled, "jaecoo-installer.apk"), overwrite = true)
        }

        // 2) Copy host ADB binary from Android SDK if present
        val sdkCandidates = listOfNotNull(
            System.getenv("ANDROID_HOME"),
            System.getenv("ANDROID_SDK_ROOT"),
            "${System.getProperty("user.home")}/Library/Android/sdk",
            "${System.getProperty("user.home")}/AppData/Local/Android/Sdk"
        ).map { File(it, "platform-tools") }

        val platformTools = sdkCandidates.firstOrNull { it.exists() }
        if (platformTools != null) {
            if (OperatingSystem.current().isWindows) {
                val winDir = File(bundled, "windows").apply { mkdirs() }
                listOf("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll").forEach { fName ->
                    val src = File(platformTools, fName)
                    if (src.exists()) src.copyTo(File(winDir, fName), overwrite = true)
                }
            } else if (OperatingSystem.current().isMacOsX) {
                val macDir = File(bundled, "mac").apply { mkdirs() }
                val src = File(platformTools, "adb")
                if (src.exists()) {
                    val dst = File(macDir, "adb")
                    src.copyTo(dst, overwrite = true)
                    dst.setExecutable(true)
                }
            }
        }
    }
}

tasks.named<Copy>("processResources") {
    dependsOn(prepareBundledAssets)
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    from(generatedBundledDir)
}

compose.desktop {
    application {
        mainClass = "com.jaecoo.studio.StudioDesktopAppKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Msi)
            packageName = "JaecooStudio"
            packageVersion = "1.0.0"
            description = "Jaecoo Studio - Standalone Wireless Car Provisioner"
            vendor = "JaecooMedia"
            includeAllModules = true

            macOS {
                bundleID = "com.jaecoo.studio"
                iconFile.set(project.file("src/main/resources/icons/jaecoo-studio.icns"))
            }
            windows {
                shortcut = true
                menu = true
                menuGroup = "JaecooMedia"
                iconFile.set(project.file("src/main/resources/icons/jaecoo-studio.ico"))
            }
        }
    }
}
