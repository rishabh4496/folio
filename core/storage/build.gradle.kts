plugins {
    alias(libs.plugins.folio.android.library)
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.mihon.unifile)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
}
