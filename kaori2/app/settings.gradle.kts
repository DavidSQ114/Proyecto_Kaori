rootProject.name = "kaori2"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

// nucleo: Kaori's logic without screens (server, AniList, filters, names…), shared with Android.
// escritorio: the screens (commonMain, shared with Android) and the Windows app (desktopMain, Compose Desktop).
// motor: the Android engine (loads the extensions; Suwayomi can't run on Android).
// movil: the Android app (escritorio's screens over motor).
include(":nucleo", ":escritorio", ":motor", ":movil")
