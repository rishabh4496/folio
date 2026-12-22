pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://www.jitpack.io")
    }
    plugins {
        id("com.android.application") version "9.5.3"
        id("com.android.library") version "9.5.3"
        id("com.android.test") version "9.5.3"
        id("androidx.room") version "2.8.5"
        id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.parcelize") version "2.4.21"
        id("com.google.devtools.ksp") version "2.3.16"
        id("com.google.dagger.hilt.android") version "2.61"
        id("com.diffplug.spotless") version "8.12.0"
        id("dev.detekt") version "2.0.0-alpha.6"
        id("androidx.baselineprofile") version "1.5.0"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://www.jitpack.io")
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "Folio"
include(
    ":app",
    ":core:common",
    ":core:designsystem",
    ":core:hardware",
    ":core:database",
    ":core:network",
    ":core:storage",
    ":core:backup",
    ":core:domain",
    ":source-bridge",
    ":source-parsers",
    ":feature:library",
    ":feature:browse",
    ":feature:reader",
    ":feature:player",
    ":feature:settings",
    ":macrobenchmark",
)
