import com.android.build.gradle.internal.api.BaseVariantOutputImpl

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.jaecoo.gmaps"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jaecoo.gmaps"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "1.5.4"

        val premiumBaseUrl = (project.findProperty("PREMIUM_BASE_URL") as? String)
            ?: "https://jaecoo-studio-portal.pages.dev"
        buildConfigField("String", "PREMIUM_BASE_URL", "\"$premiumBaseUrl\"")

        ndk {
            // Jaecoo J5 head unit (x9 for arm64) is arm64-v8a; keep APK compact
            abiFilters += listOf("arm64-v8a")
        }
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
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            // Keep com.jaecoo.gmaps cleanly installable
        }
    }

    applicationVariants.all {
        val variantName = buildType.name
        outputs.all {
            val out = this as BaseVariantOutputImpl
            out.outputFileName = if (variantName == "release") {
                "JaecooGMaps-v${defaultConfig.versionName}.apk"
            } else {
                "JaecooGMaps-v${defaultConfig.versionName}-$variantName.apk"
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)

    // Ad-free YouTube Music engine (InnerTube + NewPipe + Media3 ExoPlayer)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.ui)
    implementation(libs.newpipe.extractor)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)

    // Mozilla GeckoView (independent browser engine — does NOT use Android System WebView)
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:140.0.20250707120347")

    // MapLibre Native GL SDK (60fps native vector map without Google Play Services)
    implementation("org.maplibre.gl:android-sdk:11.8.8")
}
