import java.util.Properties

plugins {
    alias(libs.plugins.folio.android.application)
    alias(libs.plugins.kotlin.serialization)
}

val releaseSigningPropertiesFile = rootProject.file("keystore.properties")
val releaseSigningProperties =
    Properties().apply {
        if (releaseSigningPropertiesFile.isFile) {
            releaseSigningPropertiesFile.inputStream().use { load(it) }
        }
    }

fun releaseSigningValue(
    environmentName: String,
    propertyName: String,
): String? =
    providers.environmentVariable(environmentName).orNull?.takeIf(String::isNotBlank)
        ?: releaseSigningProperties.getProperty(propertyName)?.trim()?.takeIf(String::isNotEmpty)

val releaseSigningValues =
    mapOf(
        "storeFile" to releaseSigningValue("KEYSTORE_FILE", "storeFile"),
        "storePassword" to releaseSigningValue("KEYSTORE_PASSWORD", "storePassword"),
        "keyAlias" to releaseSigningValue("KEY_ALIAS", "keyAlias"),
        "keyPassword" to releaseSigningValue("KEY_PASSWORD", "keyPassword"),
    )
val releaseSigningConfigured = releaseSigningValues.values.any { !it.isNullOrBlank() }
if (releaseSigningConfigured && releaseSigningValues.values.any { it.isNullOrBlank() }) {
    throw GradleException(
        "Release signing is partially configured. Set all KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS, " +
            "and KEY_PASSWORD values, or provide all four keys in keystore.properties.",
    )
}
val releaseKeystoreFile = releaseSigningValues["storeFile"]?.let(rootProject::file)
if (releaseSigningConfigured && releaseKeystoreFile?.isFile != true) {
    throw GradleException("The configured Folio release keystore file does not exist.")
}

android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions {
        screenshotTests.create("screenshotTest") {
            engineVersion = "0.0.1-alpha16"
            targetVariants.add("standardDebug")
            dependencies {
                implementation(libs.androidx.compose.ui.tooling)
                implementation(libs.compose.screenshot.validation.api)
            }
        }
    }
    signingConfigs {
        if (releaseSigningConfigured) {
            create("folioRelease") {
                storeFile = releaseKeystoreFile
                storePassword = releaseSigningValues.getValue("storePassword")
                keyAlias = releaseSigningValues.getValue("keyAlias")
                keyPassword = releaseSigningValues.getValue("keyPassword")
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Never silently sign a release with the debug key. Missing credentials produce an unsigned artifact.
            signingConfig =
                if (releaseSigningConfigured) {
                    signingConfigs.getByName("folioRelease")
                } else {
                    null
                }
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }
    flavorDimensions += "playerEngine"
    productFlavors {
        create("standard") {
            dimension = "playerEngine"
        }
        create("proMpv") {
            dimension = "playerEngine"
        }
    }
    packaging {
        jniLibs {
            excludes +=
                setOf(
                    "lib/armeabi-v7a/libass.so",
                    "lib/armeabi-v7a/libasskt.so",
                    "lib/armeabi-v7a/libc++_shared.so",
                    "lib/x86/libass.so",
                    "lib/x86/libasskt.so",
                    "lib/x86/libc++_shared.so",
                )
        }
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            val outputAbi = output.filters.joinToString("-") { it.identifier }.ifBlank { "universal" }
            val appVersion = output.versionName.getOrElse("1.0.0")
            val flavorPrefix = if (variant.name.startsWith("proMpv")) "folio-prompv" else "folio"
            val buildTypeSuffix = if (variant.buildType == "release") "" else "-${variant.buildType}"
            output.outputFileName.set("$flavorPrefix-v$appVersion$buildTypeSuffix-$outputAbi.apk")
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.material3.adaptive.layout)
    implementation(libs.androidx.material3.adaptive.navigation)
    implementation(libs.androidx.material3.adaptive.navigation.suite)
    implementation(libs.androidx.window)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.room.runtime)
    implementation(libs.media3.cast)
    implementation(libs.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.window.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    baselineProfile(projects.macrobenchmark)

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
