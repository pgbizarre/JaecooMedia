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
        versionCode = 1
        versionName = "1.0.0"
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
        val apkDir = rootProject.file("apk")
        val latest = apkDir.listFiles { _, n -> n.startsWith("JaecooMedia-") && n.endsWith(".apk") }
            ?.maxByOrNull { it.lastModified() }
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
}
