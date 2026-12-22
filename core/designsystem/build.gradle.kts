plugins {
    alias(libs.plugins.folio.android.library)
    alias(libs.plugins.folio.android.compose)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
}
