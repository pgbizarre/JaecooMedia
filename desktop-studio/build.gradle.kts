import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.Copy
import org.gradle.internal.os.OperatingSystem
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.compose.compiler)
}

val studioVersion = "1.0.10"

group = "com.jaecoo.studio"
version = studioVersion

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.json:json:20240303")
    implementation(libs.zxing.core)
}

val generatedBundledDir = layout.buildDirectory.dir("generated-bundled")

val prepareBundledAssets = tasks.register("prepareBundledAssets") {
    outputs.dir(generatedBundledDir)
    doLast {
        val outRoot = generatedBundledDir.get().asFile
        val bundled = File(outRoot, "bundled").apply { mkdirs() }
        File(bundled, "studio-version.txt").writeText(studioVersion)

        // 1) Copy latest JaecooMedia & JaecooInstaller APKs if present in root/apk (sorted by SemVer, not mtime)
        fun parseApkSemVer(name: String): List<Int> {
            val match = Regex("""-v(\d+(?:\.\d+)*)\.apk$""").find(name) ?: return listOf(0)
            return match.groupValues[1].split(".").map { it.toIntOrNull() ?: 0 }
        }
        val semVerComparator = Comparator<File> { a, b ->
            val va = parseApkSemVer(a.name)
            val vb = parseApkSemVer(b.name)
            val maxLen = maxOf(va.size, vb.size)
            for (i in 0 until maxLen) {
                val cmp = va.getOrElse(i) { 0 }.compareTo(vb.getOrElse(i) { 0 })
                if (cmp != 0) return@Comparator cmp
            }
            a.lastModified().compareTo(b.lastModified())
        }

        val apkDir = rootProject.file("apk")
        val latestMedia = apkDir.listFiles { _, n -> n.startsWith("JaecooMedia-") && n.endsWith(".apk") }
            ?.maxWithOrNull(semVerComparator)
        if (latestMedia != null) {
            latestMedia.copyTo(File(bundled, "jaecoo-media.apk"), overwrite = true)
        }
        val latestInstaller = apkDir.listFiles { _, n -> n.startsWith("JaecooInstaller-") && n.endsWith(".apk") }
            ?.maxWithOrNull(semVerComparator)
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
            packageVersion = studioVersion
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
