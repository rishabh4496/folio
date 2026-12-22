plugins {
    alias(libs.plugins.folio.android.library)
}

dependencies {
    implementation(projects.core.domain)
    implementation(libs.mihon.unifile)
    implementation(libs.mihonapp.injekt)
    implementation(libs.rxjava)
}
