import com.android.build.gradle.internal.api.BaseVariantOutputImpl

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.jaecoo.installer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jaecoo.installer"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "1.0.12"
    }

    androidResources {
        noCompress += listOf("apk")
    }

    signingConfigs {
        create("release") {
            val ksFile = rootProject.file("keystore/jaecoo-release.jks")
            if (ksFile.exists()) {
                storeFile = ksFile
                storePassword = "jaecoo2026"
                keyAlias = "jaecoo"
                keyPassword = "jaecoo2026"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    applicationVariants.all {
        val variantName = buildType.name
        outputs.all {
            val out = this as BaseVariantOutputImpl
            out.outputFileName = if (variantName == "release") {
                "JaecooInstaller-v${defaultConfig.versionName}.apk"
            } else {
                "JaecooInstaller-v${defaultConfig.versionName}-$variantName.apk"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated-installer-assets"))
        }
    }
}

val generatedAssetsDir = layout.buildDirectory.dir("generated-installer-assets")

val bundleLatestMediaApk = tasks.register("bundleLatestMediaApk") {
    outputs.dir(generatedAssetsDir)
    doLast {
        val outDir = generatedAssetsDir.get().asFile.apply { mkdirs() }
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
        val latest = apkDir.listFiles { _, n -> n.startsWith("JaecooMedia-") && n.endsWith(".apk") }
            ?.maxWithOrNull(semVerComparator)
        if (latest != null) {
            latest.copyTo(File(outDir, "jaecoo-media.apk"), overwrite = true)
        }
    }
}

tasks.named("preBuild") {
    dependsOn(bundleLatestMediaApk)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)
}
