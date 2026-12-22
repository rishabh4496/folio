plugins {
    alias(libs.plugins.folio.quality)
    alias(libs.plugins.kotlin.compose) apply false
}

spotless {
    kotlin {
        target("src/**/*.kt")
    }
    kotlinGradle {
        target(
            "build.gradle.kts",
            "settings.gradle.kts",
            "build-logic/build.gradle.kts",
            "build-logic/settings.gradle.kts",
            "build-logic/src/main/kotlin/*.gradle.kts",
        )
    }
}
