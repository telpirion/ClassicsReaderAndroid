plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(24)

    android {
        namespace = "com.ericmschmidt.classicsreader.shared.ui"
        compileSdk = 37
        minSdk = 24
    }

    jvm("desktop")

    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":shared:core"))
                implementation("org.jetbrains.compose.runtime:runtime:${libs.versions.compose.multiplatform.get()}")
                implementation("org.jetbrains.compose.foundation:foundation:${libs.versions.compose.multiplatform.get()}")
                implementation("org.jetbrains.compose.material3:material3:${libs.versions.compose.multiplatform.get()}")
                implementation("org.jetbrains.compose.ui:ui:${libs.versions.compose.multiplatform.get()}")
                implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            }
        }
        val desktopMain by getting {
            dependencies {
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
    }
}
