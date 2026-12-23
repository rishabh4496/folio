import org.gradle.api.tasks.testing.Test

plugins {
    alias(libs.plugins.folio.android.library)
    alias(libs.plugins.folio.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.enabledSdks", "35")
}

dependencies {
    implementation(projects.core.database)
    implementation(projects.core.domain)
    implementation(projects.core.storage)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mihon.unifile)
    implementation(libs.okio)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.okhttp)

    ksp(libs.hilt.compiler)
    testImplementation(libs.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
}
