import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import plugins.mergeResources.MergeResourcesExtension

plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(androidLibs.plugins.library)

    id("multiplatform.target.jvm")
    id("multiplatform.target.wasmJs.browser")
    id("multiplatform.target.js.browser")
    id("multiplatform.target.androidLibrary")

    id("plugins.mergeResources")

    alias(libs.plugins.mavenPublish)
    id("plugins.publish.github")
    alias(libs.plugins.dokka)
    id("plugins.dokka")
}

val testResources = extensions.getByType<MergeResourcesExtension>()("audioPlayerTestResources") {
    destinationDir.set(layout.buildDirectory.dir("testResources"))
    from(rootProject.layout.projectDirectory.dir("samples/data/files/cyberworld-2")) {
        into.set("cyberworld-2")
    }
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

        jsTest {
            resources.srcDir(testResources.flatMap { it.destinationDir })
        }

        wasmJsTest {
            resources.srcDir(testResources.flatMap { it.destinationDir })

            dependencies {
                implementation(projects.modules.audioLoaderKtor)
            }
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
