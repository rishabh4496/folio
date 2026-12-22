plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    implementation("com.android.tools.build:gradle:9.5.3")
    implementation("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.4.21")
    implementation("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.3.16")
    implementation("com.google.dagger:hilt-android-gradle-plugin:2.61")
    implementation("com.diffplug.spotless:spotless-plugin-gradle:8.12.0")
    implementation("dev.detekt:detekt-gradle-plugin:2.0.0-alpha.6")
    implementation("androidx.baselineprofile:androidx.baselineprofile.gradle.plugin:1.5.0")
}
