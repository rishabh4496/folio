plugins {
    alias(libs.plugins.folio.android.feature)
}

android {
    flavorDimensions += "playerEngine"
    productFlavors {
        create("standard") {
            dimension = "playerEngine"
        }
        create("proMpv") {
            dimension = "playerEngine"
        }
    }
}

tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Runs debug unit tests for both player engine flavors."
    dependsOn("testStandardDebugUnitTest", "testProMpvDebugUnitTest")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)
    implementation(projects.core.hardware)
    implementation(projects.core.network)
    implementation(libs.okhttp)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.session)
    implementation(libs.media3.cast)
    implementation(libs.media3.effect)
    implementation(libs.media3.ui)
    implementation(libs.media3.ui.compose)
    add("standardImplementation", libs.ass.media)
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
}
