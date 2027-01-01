import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(24)
}

dependencies {
    implementation(project(":shared:core"))
    implementation(project(":shared:ui"))
    implementation("org.jetbrains.compose.ui:ui:${libs.versions.compose.multiplatform.get()}")
    implementation("org.jetbrains.compose.foundation:foundation:${libs.versions.compose.multiplatform.get()}")
    implementation("org.jetbrains.compose.material3:material3:${libs.versions.compose.multiplatform.get()}")
    implementation(libs.kotlinx.coroutines.swing)

    testImplementation(kotlin("test-junit"))
}

tasks.withType<Test> {
    systemProperty("captureStoreScreenshots", System.getProperty("captureStoreScreenshots", "false"))
}

// Reuse canonical Latin Reader EPUBs, dictionary, grammar, cover art, and Help/About docs
// directly from the existing repository modules with zero duplicate binary files in Git.
tasks.named<Copy>("processResources") {
    from(rootProject.file("latinreader/compose/src/main/assets")) {
        into("")
    }
    from(rootProject.file("latinreader/src/main/res/drawable")) {
        include("work_*.webp", "work_*.png")
        into("covers")
    }
    from(rootProject.file("core/src/main/res/drawable")) {
        include("work_*.webp", "work_*.png")
        into("covers")
    }
    from(rootProject.file("info/src/main/res/raw")) {
        include("info.md", "help.md")
        into("docs")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

compose.desktop {
    application {
        mainClass = "com.ericmschmidt.latinreader.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "Latin Reader"
            packageVersion = "3.2.0"
            description = "Read classical Latin texts with integrated Lewis dictionary, Allen & Greenough grammar, and synced English translations."
            vendor = "Telpirion.com"
            copyright = "Copyright (c) Eric Schmidt. Texts via Perseus Digital Library (CC BY-SA)."

            // Ensure jlink bundles HTTPS TLS, Ktor Java HttpClient, DOM XML parsing, and SQLite support.
            modules(
                "java.net.http",
                "java.xml",
                "java.sql",
                "java.logging",
                "java.naming",
                "jdk.crypto.ec",
                "jdk.unsupported",
            )

            windows {
                menuGroup = "Classics Reader"
                upgradeUuid = "25342e01-7c9c-4c32-9b81-29c1dbccbfde"
                perUserInstall = true
            }
        }
    }
}
