plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(kotlinLibs.plugins.serialization)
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

    sourceSets {
        commonMain.dependencies {
            api(projects.samples.loader)
            implementation(projects.modules.audioCore)
            implementation(projects.modules.audioPlayer)

            implementation(kotlinLibs.coroutines.core)
            implementation(kotlinLibs.serialization.core)

            implementation(composeLibs.jb.runtime)
            implementation(composeLibs.jb.foundation)
            implementation(composeLibs.jb.ui)
            implementation(composeLibs.jb.material3)
            implementation(composeLibs.bundles.nav3)

            implementation(libs.standard.navigation)
            implementation(libs.standard.uiResponsive)

            implementation(ktorLibs.resources)
        }

        commonTest.dependencies {
            implementation(kotlinLibs.test)
            implementation(kotlinLibs.coroutines.test)
        }
    }
}
