plugins {
    alias(libs.plugins.folio.android.feature)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.core)
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.core)
}
