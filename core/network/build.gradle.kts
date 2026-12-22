plugins {
    alias(libs.plugins.folio.android.library)
    alias(libs.plugins.folio.android.hilt)
}

dependencies {
    implementation(libs.hilt.android)
    implementation(libs.okhttp)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
}
