import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(androidLibs.plugins.library)

    id("multiplatform.target.jvm")
    id("multiplatform.target.wasmJs.browser")
    id("multiplatform.target.js.browser")
    id("multiplatform.target.androidLibrary")

    alias(libs.plugins.mavenPublish)
    id("plugins.publish.github")
    alias(libs.plugins.dokka)
    id("plugins.dokka")
}

kotlin {
    explicitApi()

    android {
        namespace = "dev.stashy.kmplayer.audio.loader.compose"
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        binaries.library()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.modules.audioCore)
            api(composeLibs.jb.components.resources)

            implementation(kotlinLibs.coroutines.core)
            implementation(composeLibs.jb.runtime)
        }

        commonTest.dependencies {
            implementation(kotlinLibs.test)
            implementation(kotlinLibs.coroutines.test)
        }

        jvmMain.dependencies {
            implementation(projects.modules.audioLoaderFile)
        }

        androidMain.dependencies {
            implementation(projects.modules.audioLoaderFile)
        }

        webMain.dependencies {
            implementation(projects.modules.audioLoaderKtor)
        }
    }
}
