// Lo que cambia según el sistema: inicio de sesión, gestor de archivos y ventanas de los emuladores.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    implementation(libs.jna)
    implementation(libs.jna.platform)
}

