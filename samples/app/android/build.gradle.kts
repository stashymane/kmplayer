import org.gradle.api.JavaVersion

plugins {
    alias(androidLibs.plugins.application)
    alias(kotlinLibs.plugins.composeCompiler)

    id("android.androidApp")
}

android {
    namespace = "dev.stashy.kmplayer.samples.app.android"

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(projects.samples.app.common)
    implementation(projects.samples.loader)
    implementation(androidLibs.androidx.activity.compose)
}
