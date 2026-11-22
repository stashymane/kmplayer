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

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "dev.stashy.kmplayer.audio.player"
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        binaries.library()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.modules.audioCore)
            implementation(kotlinLibs.coroutines.core)
            implementation(libs.standard.coroutineUtil)
        }

        commonTest.dependencies {
            implementation(kotlinLibs.test)
            implementation(kotlinLibs.coroutines.test)
        }

        webMain.dependencies {
            implementation(kotlinLibs.coroutines.core)
            implementation(kotlinLibs.browser)
        }

        jvmMain.dependencies {
            implementation(libs.jlayer)
        }

        androidMain.dependencies {
            implementation(libs.media3.common)
            implementation(libs.media3.datasource)
            implementation(libs.media3.exoplayer)
            implementation(libs.startup.runtime)
        }
    }
}
