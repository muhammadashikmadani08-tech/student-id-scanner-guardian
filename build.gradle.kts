// Top-level build file — GUARDIAN variant (Firebase, read-only).
// Versions mirror the cloud app exactly: AGP 8.5.2, Kotlin 1.9.24,
// google-services 4.4.2. Gradle 8.7 via gradle-wrapper.properties.
plugins {
    id("com.android.application") version "8.5.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    // NOTE: no org.jetbrains.kotlin.plugin.compose plugin for Kotlin 1.9.x —
    // Compose uses composeOptions.kotlinCompilerExtensionVersion below (1.5.14),
    // exactly as in the cloud app.
    id("com.google.gms.google-services") version "4.4.2" apply false
}
