plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing: if the build environment provides a keystore, the release build uses it
// (the SAME key must sign every future release, or the app cannot be updated in place).
// Otherwise the release APK is left unsigned (F-Droid signs or compares it itself).
// The alias and the secret names stay "selflock" on purpose: a key you already saved keeps working.
val keystorePath: String? = System.getenv("KEYSTORE_FILE")
val haveKeystore: Boolean = keystorePath != null && File(keystorePath).exists()

android {
    namespace = "dev.focaryn"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.focaryn"
        minSdk = 30
        targetSdk = 34
        // versionCode must grow with every release that should update an installed copy.
        versionCode = 10
        versionName = "3.2.0-alpha1"
    }

    signingConfigs {
        create("selflock") {
            if (haveKeystore) {
                storeFile = File(keystorePath!!)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Shrinks the libraries only: our own code is kept whole and nothing is renamed (proguard-rules.pro).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (haveKeystore) signingConfigs.getByName("selflock") else null
        }
    }

    // No encrypted list of libraries inside the APK: nobody but Google can read it, and F-Droid rejects it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // Shizuku: only used to notice that it is running (listener), never to run anything.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    testImplementation("junit:junit:4.13.2")
    // The Android stub of org.json does nothing in plain JVM tests; this is the real library.
    testImplementation("org.json:json:20240303")
}
