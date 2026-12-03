import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    implementation(project(":platform"))
    implementation(compose.desktop.currentOs)
    implementation(libs.material3)
    implementation(libs.material.icons.extended)
    implementation(libs.coroutines.swing)
    implementation(libs.compose.native.tray)
}

compose.desktop {
    application {
        mainClass = "com.gucodero.avdtoolbox.app.MainKt"
        // Empaquetar con el JDK 21 del toolchain (trae jpackage), no con el de JAVA_HOME: el JBR de
        // Android Studio, por ejemplo, no lo incluye.
        javaHome = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) }
            .get().metadata.installationPath.asFile.absolutePath
        jvmArgs += listOf("-Dapple.awt.UIElement=true", "-Xmx256m", "-XX:+UseSerialGC")

        buildTypes.release.proguard {
            configurationFiles.from(project.file("proguard-rules.pro"))
            obfuscate.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "AVD Toolbox"
            // MAYOR.MENOR.PARCHE (numérico: lo exigen el .msi y el .dmg). En CI sale del tag; en local, de gradle.properties.
            packageVersion = providers.gradleProperty("appVersion").get()
            description = "Gestor de emuladores Android (AVD) en la bandeja del sistema"
            vendor = "Gucodero"
            // java.desktop/AWT, prefs, jdk.unsupported (JNA) y lo que pide Compose.
            modules("java.prefs", "jdk.unsupported", "jdk.accessibility")

            macOS {
                bundleID = "com.gucodero.avdtoolbox"
                iconFile.set(rootProject.file("Resources/AppIcon.icns"))
                minimumSystemVersion = "12.0"
                // Sin ícono en el Dock: es una app de barra de menú.
                infoPlist {
                    extraKeysRawXml = """
                        <key>LSUIElement</key>
                        <true/>
                    """.trimIndent()
                }
            }
            windows {
                menuGroup = "AVD Toolbox"
                perUserInstall = true
                upgradeUuid = "5f1d8f8e-7d2b-4b77-9a0e-2a7c4f0b1c31"
                iconFile.set(rootProject.file("Resources/AppIcon.ico"))
            }
            linux {
                packageName = "avd-toolbox"
                iconFile.set(rootProject.file("Resources/AppIcon.png"))
            }
        }
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // Las pruebas de render dibujan con datos reales del equipo: solo bajo pedido (-Prender).
    enabled = project.hasProperty("render") || project.hasProperty("emulator")
    if (project.hasProperty("render")) filter { includeTestsMatching("*RenderTest") }
    if (project.hasProperty("emulator")) {
        filter { includeTestsMatching("*EmulatorCycleTest") }
        systemProperty("emulator", project.property("emulator").toString())
        testLogging { showStandardStreams = true }
        outputs.upToDateWhen { false }
    }
}
