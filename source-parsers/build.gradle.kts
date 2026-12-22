plugins {
    alias(libs.plugins.folio.android.library)
    alias(libs.plugins.folio.android.hilt)
}

dependencies {
    implementation(projects.core.domain)
    implementation(projects.core.network)
    implementation(libs.okhttp)
    implementation(libs.kotatsu.parsers.redo) {
        exclude(group = "org.json", module = "json")
    }
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
}
