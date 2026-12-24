plugins {
    alias(libs.plugins.folio.android.feature)
    alias(libs.plugins.folio.android.hilt)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)
    implementation(projects.core.backup)
    implementation(projects.core.storage)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.mihon.unifile)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
}
