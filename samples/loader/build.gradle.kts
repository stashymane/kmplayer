import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.resources.ResourcesExtension
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(kotlinLibs.plugins.composeCompiler)
    alias(composeLibs.plugins.compose)
    alias(androidLibs.plugins.library)

    id("multiplatform.target.jvm")
    id("multiplatform.target.wasmJs.browser")
    id("multiplatform.target.androidLibrary")
}

kotlin {
    android {
        namespace = "dev.stashy.kmplayer.samples.loader"
        androidResources.enable = true
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.modules.audioCore)
            api(projects.modules.audioLoaderComposeResources)

            implementation(kotlinLibs.coroutines.core)
            implementation(composeLibs.jb.runtime)
            implementation(composeLibs.jb.components.resources)
        }

        jvmTest.dependencies {
            implementation(kotlinLibs.test)
            implementation(kotlinLibs.coroutines.test)
        }
    }
}

configure<ComposeExtension> {
    configure<ResourcesExtension> {
        packageOfResClass = "dev.stashy.kmplayer.samples.loader"

        customDirectory(
            "commonMain",
            provider { layout.projectDirectory.dir("../data") },
        )
    }
}
