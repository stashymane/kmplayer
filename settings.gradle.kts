import settings.githubPackages

rootProject.name = "kmplayer"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
    }

    includeBuild("conventions")
    includeBuild("conventions/settings-plugin")
}

plugins {
    id("settings.githubPackages")
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()

        githubPackages("stashymane/standard")
    }

    versionCatalogs {
        register("kotlinLibs") {
            from(files("gradle/kotlin.versions.toml"))
        }
        register("ktorLibs") {
            from("io.ktor:ktor-version-catalog:3.6.0")
        }
        register("composeLibs") {
            from(files("gradle/compose.versions.toml"))
        }
        register("androidLibs") {
            from(files("gradle/android.versions.toml"))
        }
    }
}

include(
    "docs",
    "modules:audio-cache",
    "modules:audio-core",
    "modules:audio-loader-compose-resources",
    "modules:audio-loader-file",
    "modules:audio-loader-jvm-resources",
    "modules:audio-loader-ktor",
    "modules:audio-player",
    "samples:app:common",
    "samples:app:desktop",
    "samples:app:web",
    "samples:app:android",
    "samples:loader",
    "samples:simple",
)
