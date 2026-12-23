plugins {
    alias(libs.plugins.folio.android.library)
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit4)
}
