plugins {
    alias(libs.plugins.folio.android.feature)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)
}
