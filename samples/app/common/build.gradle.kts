import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(kotlinLibs.plugins.composeCompiler)
    alias(composeLibs.plugins.compose)
    alias(androidLibs.plugins.library)

    id("multiplatform.target.jvmDesktop")
    id("multiplatform.target.wasmJs.browser")
    id("multiplatform.target.androidLibrary")
}

kotlin {
    android {
        namespace = "dev.stashy.kmplayer.samples.app"
        androidResources.enable = true
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.samples.loader)
            implementation(projects.modules.audioCore)
            implementation(projects.modules.audioPlayer)

            implementation(kotlinLibs.coroutines.core)

            implementation(composeLibs.jb.runtime)
            implementation(composeLibs.jb.animation)
            implementation(composeLibs.jb.foundation)
            implementation(composeLibs.lifecycle.viewmodel.compose)
            implementation(composeLibs.jb.ui)
            implementation(composeLibs.jb.material3)

            implementation(libs.standard.uiAnimation)
            implementation(libs.standard.uiResponsive)
        }

        commonTest.dependencies {
            implementation(kotlinLibs.test)
            implementation(kotlinLibs.coroutines.test)
        }
    }
}
