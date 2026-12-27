import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
    id("com.android.library")
}

val ktor = "3.2.3"
val coil = "3.3.0"

kotlin {
    // Windows (desktopMain) and Android (androidMain, used by :movil) share commonMain: the screens
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":nucleo"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
            implementation("io.ktor:ktor-client-core:$ktor")
            implementation("io.coil-kt.coil3:coil-compose:$coil")
            implementation("io.coil-kt.coil3:coil-network-ktor3:$coil")
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
            }
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
                implementation("io.ktor:ktor-client-okhttp:$ktor")
                // Background music (Apariencia › Música): Java plays WAV/AIFF by itself; these teach it MP3, OGG
                // Vorbis and FLAC (Java Sound plug-ins, pure Java, ~600 KB in all, LGPL)
                implementation("com.googlecode.soundlibs:mp3spi:1.9.5.4") { exclude(group = "junit") }  // its pom wrongly asks for JUnit
                implementation("com.googlecode.soundlibs:vorbisspi:1.0.3.3")
                implementation("org.jflac:jflac-codec:1.5.2")
                // AAC (M4A, also "DASH" ones through LectorM4a.kt), pure Java, no dependencies (public domain/Apache 2.0, ~640 KB)
                implementation("com.tianscar.javasound:jaad:0.9.4")
            }
        }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:$ktor")
            implementation("androidx.core:core:1.15.0")  // FileProvider (copy and share pictures)
        }
    }
}

android {
    namespace = "kaori.escritorio"
    compileSdk = 36
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.desktop {
    application {
        mainClass = "kaori.MainKt"
        // Kaori 2 runs on Java 21+ (24 here): its server (Suwayomi, built for 21) runs inside it. Builds still use 17
        javaHome = System.getenv("KAORI_JDK_PROGRAMA") ?: "C:/Program Files/Java/jdk-24"
        jvmArgs += listOf("-Dfile.encoding=UTF-8")
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Kaori2"
            packageVersion = "2.0.0"
            // What Windows shows in the .exe's properties (an antivirus also looks for it)
            vendor = "Proyecto Kaori"
            description = "Kaori 2: lector de manga, manhwa y manhua"
            copyright = "Proyecto Kaori (GPL v3)"
            // As suggestRuntimeModules says, plus jdk.crypto.ec: the elliptic-curve ciphers of HTTPS (AniList,
            // MangaUpdates, MyMemory), loaded as a service so no tool sees they are needed
            modules("java.instrument", "java.management", "java.net.http", "jdk.unsupported", "jdk.crypto.ec")
            // The server inside Kaori 2 uses much more of Java (SQL, naming, scripting, zip file systems…)
            includeAllModules = true
            // The book-and-sun icon drawn by Icono.kt (redraw it with -Dkaori.icono=icono)
            windows {
                iconFile.set(project.file("icono/kaori2.ico"))
                menuGroup = "Kaori"
            }
        }
    }
}
