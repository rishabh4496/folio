plugins {
    alias(libs.plugins.folio.android.library)
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.androidx.paging.common)
    testImplementation(libs.junit4)
}
