plugins {
    id("com.diffplug.spotless")
    id("dev.detekt")
}

spotless {
    kotlin {
        ktlint()
    }
    kotlinGradle {
        ktlint()
    }
}
