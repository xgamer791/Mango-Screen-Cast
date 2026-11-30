plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI sets these: every published build gets a higher version code than any
// before it, and is signed with the same permanent key so the TV can update
// itself. Local builds fall back to the debug key.
val keystorePath: String? = System.getenv("MANGO_KEYSTORE_FILE")
val buildVersionCode = System.getenv("MANGO_VERSION_CODE")?.toIntOrNull() ?: 3
val buildVersionName = System.getenv("MANGO_VERSION_NAME") ?: "1.2.0-local"
// Where the app looks for updates: this repository's latest GitHub Release.
val updateRepository = System.getenv("GITHUB_REPOSITORY") ?: "xgamer791/Mango-Screen-Cast"

android {
    namespace = "com.mangoscreencast.tv"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.mangoscreencast.tv"
        // Android 7 covers older Fire TV sticks. Low-latency features that
        // need newer Android are switched on at runtime.
        minSdk = 24
        targetSdk = 35
        versionCode = buildVersionCode
        versionName = buildVersionName
        buildConfigField(
            "String", "UPDATE_BASE_URL",
            "\"https://github.com/$updateRepository/releases/latest/download/\"",
        )
        // Where the Moonlight page (tv-dashboard/) is on the web: this repository's GitHub Pages. The TV takes a newer
        // page from there between updates of the app (goat/MoonlightActivity.kt).
        buildConfigField(
            "String", "DASHBOARD_URL",
            "\"https://${updateRepository.substringBefore('/').lowercase()}.github.io/${updateRepository.substringAfter('/')}/tv-dashboard/\"",
        )

        ndk {
            // TVs and streaming sticks are ARM; x86_64 is for the emulator.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // The Moonlight page (goat/MoonlightActivity.kt) is tv-dashboard/ at the top of the repository: the app carries
    // those files as its assets, and GitHub Pages shows the same ones as a sample.
    sourceSets.getByName("main").assets.srcDir("../../tv-dashboard")

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("MANGO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MANGO_KEY_ALIAS")
                keyPassword = System.getenv("MANGO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = true
        prefab = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Layout tests (Robolectric) read the app's real resources.
        unitTests.isIncludeAndroidResources = true
    }
}

// Robolectric brings Conscrypt for the JVM; Android's (for shell/TvShell.kt) can't load its native code there.
configurations.matching { it.name.contains("UnitTest") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    // Prebuilt OpenSSL for the NDK, published by Google. UxPlay uses it for
    // AirPlay pairing and stream decryption.
    implementation("com.android.ndk.thirdparty:openssl:1.1.1q-beta-1")
    // Mango's line to the TV's own shell, over Wireless debugging (shell/TvShell.kt), to delete an app
    // built into the TV: LibADB Android's adb client and pairing, Conscrypt for adb's TLS 1.3, and
    // Bouncy Castle to make the certificate the TV pairs with.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM tests (android.jar only has stubs).
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
