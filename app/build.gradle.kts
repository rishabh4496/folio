plugins {
    alias(libs.plugins.folio.android.application)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.hardware)
    implementation(projects.core.database)
    implementation(projects.core.network)
    implementation(projects.core.storage)
    implementation(projects.core.backup)
    implementation(projects.core.domain)
    implementation(projects.sourceBridge)
    implementation(projects.sourceParsers)
    implementation(projects.feature.library)
    implementation(projects.feature.browse)
    implementation(projects.feature.reader)
    implementation(projects.feature.player)
    implementation(projects.feature.settings)
}
