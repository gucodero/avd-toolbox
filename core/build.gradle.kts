// Lógica sin interfaz: SDK, AVDs (config.ini), imágenes de sistema y emuladores en ejecución.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin { jvmToolchain(21) }

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test { useJUnitPlatform() }
