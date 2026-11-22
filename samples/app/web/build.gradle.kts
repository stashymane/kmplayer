import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(kotlinLibs.plugins.composeCompiler)
    alias(composeLibs.plugins.compose)

    id("multiplatform.target.wasmJs.browser")
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(projects.samples.app.common)
            implementation(projects.samples.loader)

            implementation(composeLibs.jb.runtime)
            implementation(composeLibs.jb.ui)
            implementation(composeLibs.jb.components.resources)
        }
    }
}
