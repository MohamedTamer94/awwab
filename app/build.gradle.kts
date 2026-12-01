import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.awwab"
    // GeckoView needs the 37.2 SDK to compile against; targetSdk (runtime behavior) stays 36.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.awwab"
        minSdk = 26
        targetSdk = 36
        versionName = "0.9.0"

        // Self-updater: GitHub "owner/repo" the releases come from (blank hides the updater), and an off switch
        // for stores that forbid self-updaters (F-Droid): ./gradlew -Pawwab.updater=false ...
        val updateRepo = (findProperty("awwab.updateRepo") as String?).orEmpty()
        val updaterOn = (findProperty("awwab.updater") as String?)?.toBoolean() ?: true
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
        buildConfigField("boolean", "UPDATER_ENABLED", updaterOn.toString())
    }

    // The browser engine ships per CPU type, so there are two builds. "arm64" is for almost every
    // phone; "arm32" is for phones running 32-bit Android (some have a 64-bit chip but a 32-bit
    // system, e.g. Galaxy A13). arm64 gets the higher versionCode so a 64-bit phone that has both
    // available is never moved down to the 32-bit build.
    flavorDimensions += "abi"
    productFlavors {
        create("arm64") {
            dimension = "abi"
            ndk { abiFilters += "arm64-v8a" }
            versionCode = 9002 // (major*10000 + minor*100 + patch) * 10 + 2, see docs/updates-plan.md
        }
        create("arm32") {
            dimension = "abi"
            ndk { abiFilters += "armeabi-v7a" }
            versionCode = 9001 // same formula, + 1 so arm64 always wins
            versionNameSuffix = "-arm32"
        }
    }

    // The release key lives outside the repo; keystore.properties (gitignored) points at it. Without the
    // file the release build still works but stays unsigned, so a missing key can never be mistaken for a
    // signed build.
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Models are memory-mapped straight from the APK, so they must not be compressed.
    androidResources {
        // AGP's default also skips every directory starting with "_", which silently dropped uBlock's
        // _locales/ from the APK, so Gecko refused the extension ("Extension is invalid", default_locale
        // points at a folder that was missing). This is the default pattern without the "<dir>_*" part.
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~"
        noCompress += listOf("tflite", "mp3") // mp3: played straight from the APK
    }

    // Compress the browser engine inside the APK: about half the download, which matters
    // most for people who get Awwab as a shared APK on mobile data.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.spake2.android) // Fortress self-setup: adb pairing (native BoringSSL SPAKE2, ~90 KB)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment) // GeckoView pulls Fragment 1.1; activity results need 1.3+
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    "arm64Implementation"(libs.geckoview.arm64)
    "arm32Implementation"(libs.geckoview.arm32)
    implementation(libs.swiperefresh)
    implementation(libs.litert) // on-device image filter (Apache-2.0)
    implementation(libs.onnxruntime.android) // browser music filter: DPDFNet (MIT)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.onnxruntime.jvm) // runs the music filter engine on the desktop in unit tests
}

// Unit tests run the music filter engine with the desktop ONNX Runtime (same Java API); keep the Android
// one off the test classpath so the two don't clash.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime-android")
}
