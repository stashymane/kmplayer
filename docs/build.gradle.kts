plugins {
    alias(libs.plugins.dokka)
    id("plugins.dokka")
}

dependencies {
    dokka(project(":modules:audio-core"))
    dokka(project(":modules:audio-cache"))
    dokka(project(":modules:audio-player"))
    dokka(project(":modules:audio-loader-ktor"))
    dokka(project(":modules:audio-loader-file"))
    dokka(project(":modules:audio-loader-jvm-resources"))
    dokka(project(":modules:audio-loader-compose-resources"))
}

dokka {
    moduleName = "kmplayer"
}
