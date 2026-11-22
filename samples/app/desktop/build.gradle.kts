plugins {
    alias(kotlinLibs.plugins.multiplatform)
    alias(kotlinLibs.plugins.composeCompiler)
    alias(composeLibs.plugins.compose)

    id("multiplatform.target.jvmDesktop")
}

kotlin {
    sourceSets {
        desktopMain.dependencies {
            implementation(projects.samples.app.common)
            implementation(projects.samples.loader)

            implementation(composeLibs.jb.runtime)
            implementation(composeLibs.jb.ui)
            implementation(kotlinLibs.coroutines.swing)
        }
    }
}

compose.desktop {
    application {
        mainClass = "dev.stashy.kmplayer.samples.app.desktop.MainKt"
    }
}
