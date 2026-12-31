plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
}

// The release is signed only where the key is given, as docs/SIGNING.md explains. The key is never in the repository.
val signing = listOf("AETHERRF_KEYSTORE", "AETHERRF_KEYSTORE_PASSWORD", "AETHERRF_KEY_ALIAS").map { System.getenv(it).orEmpty() }
val signs = signing.all { it.isNotEmpty() }

android {
    namespace = "aetherrf.app"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.lithix_src.aetherrf"
        minSdk = 31
        // Android 17 asks apps for 37 for a permission to reach the local network, which Tailscale may fall under. See docs/ANDROID.md.
        targetSdk = 36
        versionCode = 7
        versionName = "0.6.0-beta.1"
    }
    signingConfigs {
        if (signs) create("owner") {
            storeFile = file(signing[0]); storePassword = signing[1]; keyAlias = signing[2]; keyPassword = signing[1]
        }
    }
    buildTypes {
        release { if (signs) signingConfig = signingConfigs.getByName("owner") }
        debug { applicationIdSuffix = ".debug"; versionNameSuffix = "-debug" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.systemProperty("robolectric.graphicsMode", "NATIVE"); it.systemProperty("robolectric.pixelCopyRenderMode", "hardware"); it.systemProperty("shots", rootProject.layout.buildDirectory.dir("shots").get().asFile.path); it.maxHeapSize = "2g"; it.inputs.property("map", System.getenv("AETHERRF_MAP") ?: "") }
    }
    lint { abortOnError = true; warningsAsErrors = false; disable += listOf("OldTargetApi", "GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion") }
}

dependencies {
    implementation("aetherrf:core:0.6.0")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.0")
    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")
    implementation("com.google.zxing:core:3.5.4")

    // Plays television. Its own screens are not used, and nothing of it reaches the network: the app gives it the pieces.
    implementation("androidx.media3:media3-exoplayer:1.11.2")

    testImplementation(testFixtures("aetherrf:core:0.6.0"))
    testImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.robolectric:robolectric:4.18.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
