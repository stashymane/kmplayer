plugins {
    alias(kotlinLibs.plugins.jvm)
    application
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(projects.modules.audioCore)
    implementation(projects.modules.audioCache)
    implementation(projects.modules.audioLoaderFile)
    implementation(projects.modules.audioLoaderKtor)
    implementation(projects.modules.audioPlayer)

    implementation(projects.samples.loader)

    implementation(kotlinLibs.coroutines.core)
    implementation(ktorLibs.client.cio)
}

application {
    mainClass.set("dev.stashy.kmplayer.samples.player.MainKt")
}
