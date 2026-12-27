// Versions in one place; each module applies what it needs
plugins {
    kotlin("multiplatform") version "2.2.20" apply false
    kotlin("plugin.compose") version "2.2.20" apply false
    kotlin("plugin.serialization") version "2.2.20" apply false
    id("org.jetbrains.compose") version "1.9.0" apply false
    // Android (Kaori 2 para el móvil): the library modules (nucleo, escritorio) and the app (movil)
    id("com.android.library") version "8.11.1" apply false
    id("com.android.application") version "8.11.1" apply false
    kotlin("android") version "2.2.20" apply false
}
