// Kaori 2 para Android: the same screens as the PC (escritorio's commonMain) over an engine of its own, since
// Suwayomi can't run on Android: :motor loads the extensions itself.
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

val ktor = "3.2.3"

// The release key lives in ..\firma (outside the repository, never published): without it, release builds come out
// unsigned. firma\clave.properties: storeFile, storePassword, keyAlias, keyPassword.
val firma = rootProject.file("../firma/clave.properties").takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}
val coil = "3.3.0"

android {
    namespace = "kaori.movil"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.proyectokaori.kaori2"
        minSdk = 28
        targetSdk = 36
        // Raised on every APK published (the updater compares it with latest-android.json's «release»)
        // (-Pkaori.version=N and -Pkaori.actualizaciones=<url> only to try the updater before publishing)
        versionCode = (findProperty("kaori.version") as String?)?.toInt() ?: 1
        versionName = "2.0-android-$versionCode"
        buildConfigField("String", "ACTUALIZACIONES", "\"" + ((findProperty("kaori.actualizaciones") as String?)
            ?: "https://raw.githubusercontent.com/DavidSQ114/Proyecto_Kaori/main/actualizaciones-kaori2/latest-android.json") + "\"")
    }
    signingConfigs {
        if (firma != null) create("kaori") {
            storeFile = rootProject.file("../firma/" + firma.getProperty("storeFile"))
            storePassword = firma.getProperty("storePassword")
            keyAlias = firma.getProperty("keyAlias")
            keyPassword = firma.getProperty("keyPassword")
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        // No shrinking: the extensions are loaded at run time and use the app's libraries as they are
        release {
            isMinifyEnabled = false
            if (firma != null) signingConfig = signingConfigs.getByName("kaori")
        }
    }
    packaging { resources { excludes += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties", "META-INF/DEPENDENCIES", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") } }
    // The extensions are loaded with DelegateLastClassLoader; multidex isn't needed from Android 5
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":nucleo"))
    implementation(project(":escritorio"))
    implementation(project(":motor"))
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.ui)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.ktor:ktor-client-okhttp:$ktor")
    implementation("io.coil-kt.coil3:coil-compose:$coil")
    implementation("io.coil-kt.coil3:coil-network-ktor3:$coil")
}
