plugins {
    alias(libs.plugins.folio.android.library)
}

dependencies {
    implementation(libs.okhttp)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.jsoup)
    implementation(libs.kotlinx.coroutines.android)
}
