plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
    id("folio.quality")
}

android {
    namespace = "com.folio.macrobenchmark"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 1
            }
    }
    targetProjectPath = ":app"

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
        missingDimensionStrategy("playerEngine", "standard")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    lint {
        abortOnError = true
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.test.core)
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.kotlinx.coroutines.core)
    implementation(projects.core.database)
    implementation(projects.core.domain)
}
