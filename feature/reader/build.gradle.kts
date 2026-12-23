plugins {
    alias(libs.plugins.folio.android.feature)
}

val localNcnnSource = providers.environmentVariable("FOLIO_NCNN_SOURCE_DIR").orNull

android {
    ndkVersion = "30.0.16248370"

    defaultConfig {
        ndk {
            abiFilters += setOf("arm64-v8a", "x86_64", "armeabi-v7a")
        }
        if (localNcnnSource != null) {
            externalNativeBuild {
                cmake {
                    arguments += "-DFETCHCONTENT_SOURCE_DIR_NCNN=${file(localNcnnSource).absolutePath}"
                }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.telephoto.zoomable)
    implementation(libs.telephoto.zoomable.image.coil3)
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
}
