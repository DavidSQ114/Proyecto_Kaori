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

// nucleo: Kaori's logic without screens (server, AniList, filters, names…), shared with Android later.
// escritorio: the Windows app (Compose Desktop).
include(":nucleo", ":escritorio")
