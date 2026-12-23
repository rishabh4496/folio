plugins {
    alias(libs.plugins.folio.android.library)
    alias(libs.plugins.folio.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(projects.core.backup)
    implementation(projects.core.domain)
    implementation(projects.core.network)
    implementation(projects.core.storage)
    implementation(projects.sourceParsers)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.mihon.unifile)
    implementation(libs.mihonapp.injekt)
    implementation(libs.rxjava)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.androidx.paging.common)
    testImplementation(libs.okhttp.mockwebserver)
}
