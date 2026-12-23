plugins {
    alias(libs.plugins.folio.android.application)
    alias(libs.plugins.kotlin.serialization)
}

android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions {
        screenshotTests.create("screenshotTest") {
            engineVersion = "0.0.1-alpha16"
            targetVariants.add("standardDebug")
            dependencies {
                implementation(libs.androidx.compose.ui.tooling)
                implementation(libs.compose.screenshot.validation.api)
            }
        }
    }
    flavorDimensions += "playerEngine"
    productFlavors {
        create("standard") {
            dimension = "playerEngine"
        }
        create("proMpv") {
            dimension = "playerEngine"
        }
    }
    packaging {
        jniLibs {
            excludes +=
                setOf(
                    "lib/armeabi-v7a/libass.so",
                    "lib/armeabi-v7a/libasskt.so",
                    "lib/armeabi-v7a/libc++_shared.so",
                    "lib/x86/libass.so",
                    "lib/x86/libasskt.so",
                    "lib/x86/libc++_shared.so",
                )
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.material3.adaptive.layout)
    implementation(libs.androidx.material3.adaptive.navigation)
    implementation(libs.androidx.material3.adaptive.navigation.suite)
    implementation(libs.androidx.window)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.biometric)
    implementation(libs.media3.cast)
    implementation(libs.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.window.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.hardware)
    implementation(projects.core.database)
    implementation(projects.core.network)
    implementation(projects.core.storage)
    implementation(projects.core.backup)
    implementation(projects.core.domain)
    implementation(projects.sourceBridge)
    implementation(projects.sourceParsers)
    implementation(projects.feature.library)
    implementation(projects.feature.browse)
    implementation(projects.feature.reader)
    implementation(projects.feature.player)
    implementation(projects.feature.settings)
}
