plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    // Google services plugin: reads app/google-services.json and generates
    // the Firebase config. The build FAILS without a google-services.json
    // that contains an Android client entry for THIS package
    // (com.institution.idscanner.guardian) — see README-GUARDIAN.md.
    // The file copied from the cloud app is only a placeholder until a
    // fresh one is downloaded after adding this package in Firebase
    // console. Do not remove this plugin.
    id("com.google.gms.google-services")
}

android {
    namespace = "com.institution.idscanner.guardian"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.institution.idscanner.guardian"
        minSdk = 24
        targetSdk = 34
        versionCode = 9
        versionName = "1.8"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Fixed debug keystore, same pattern as the cloud app: the file
    // keystore/debug.keystore is the cloud app's standard debug keystore
    // (byte-identical copy; standard public debug credentials) so every
    // build signs with the SAME SHA-1. That fingerprint must ALSO be
    // registered for THIS package's Android app entry in Firebase
    // console (Phone Auth / FCM need it). This is a DEBUG keystore —
    // it is safe to commit and must never be used for a release build.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")

    // No CameraX, no ML Kit, no Storage, no Coil:
    // this app never scans, never uploads photos and never edits data.
    // Student photos stay on the scanner phone only (see Models.kt), so
    // Coil is deliberately not included — the UI shows an initial
    // letter avatar instead of trying to load a photoUrl that cannot
    // resolve on this phone. Google sign-in IS included (play-services-auth
    // below): it is the easiest guardian login, same pattern as the
    // cloud app.

    // Firebase (BOM 33.7.0, same as the cloud app). Auth = Google +
    // Email/Password (no phone/OTP); Firestore = read-only guardian reads;
    // Messaging = FCM token + incoming attendance notifications.
    // firebase-auth-ktx is kept as-is: phone auth is part of the same
    // artifact, so there is no separate phone dependency to remove.
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")

    // Google sign-in (classic GoogleSignInClient API, same as the cloud app)
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    // Task.await() extensions for Firebase Task APIs
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Home-screen widget refresh: WorkManager periodic work (15 min).
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
