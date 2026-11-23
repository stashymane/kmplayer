rootProject.name = "kmplayer"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
    }

    includeBuild("conventions")
}

val githubUser = with(providers) {
    gradleProperty("gpr.user").orElse(environmentVariable("GITHUB_ACTOR"))
}
val githubToken = with(providers) {
    gradleProperty("gpr.key").orElse(environmentVariable("GITHUB_TOKEN"))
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

        githubUser.orNull?.let { user ->
            githubToken.orNull?.let { key ->
                maven {
                    name = "githubPackages"
                    url = uri("https://maven.pkg.github.com/stashymane/standard")
                    credentials {
                        username = user
                        password = key
                    }
                }
            }
        }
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

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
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
