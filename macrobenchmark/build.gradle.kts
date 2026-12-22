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
    }

    lint {
        abortOnError = true
    }
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.junit)
}
