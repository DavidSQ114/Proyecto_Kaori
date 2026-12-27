// Kaori 2's engine for Android: what Suwayomi does on the PC, inside the app. Loads the Keiyoushi extensions
// (APKs, checked against the repository's signing key) and gives them what they were built against: Mihon's
// source API (eu.kanade.tachiyomi.*, copied from Mihon, Apache 2.0), OkHttp, Jsoup, Injekt and androidx
// preferences. Implements nucleo's Servidor, so the screens don't know the difference.
plugins {
    id("com.android.library")
    kotlin("android")
    kotlin("plugin.serialization")
}

android {
    namespace = "kaori.motor"
    compileSdk = 36
    defaultConfig {
        minSdk = 28
        // What the extensions call must survive (they aren't seen when the app is shrunk)
        consumerProguardFiles("consumer-proguard.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.addAll("kotlinx.serialization.ExperimentalSerializationApi", "kotlin.time.ExperimentalTime")
        // Mihon's parseAs takes its Json as a context parameter (what the extensions were built against)
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

val okhttp = "5.3.2"

dependencies {
    api(project(":nucleo"))
    // The extensions are built against these (compileOnly on their side): the app must give them
    api("com.squareup.okhttp3:okhttp:$okhttp")
    api("com.squareup.okhttp3:okhttp-brotli:$okhttp")
    api("com.squareup.okhttp3:okhttp-zstd:$okhttp")
    api("org.jsoup:jsoup:1.23.2")
    api("uy.kohesive.injekt:injekt-core:1.16.1")
    api("io.reactivex:rxjava:1.3.8")
    api("androidx.preference:preference-ktx:1.2.1")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.9.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json-okio:1.9.0")
    // 1.11: the extensions call runBlockingK, new in it (Suwayomi brings 1.11 too)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
}
