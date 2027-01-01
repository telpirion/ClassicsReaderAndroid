plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(24)

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "com.ericmschmidt.classicsreader.shared.core"
        compileSdk = 37
        minSdk = 24
        withHostTest {}
    }

    jvm("desktop")

    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(libs.kotlinx.coroutines.core)
                api(libs.kotlinx.serialization.json)
                api(libs.androidx.datastore.preferences.core)
                api(libs.androidx.sqlite)
                api(libs.okio)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }

        val jvmAndAndroidMain by creating {
            dependsOn(commonMain)
        }
        val androidMain by getting {
            dependsOn(jvmAndAndroidMain)
            dependencies {
                api(libs.androidx.sqlite.framework)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmAndAndroidMain)
            dependencies {
                api(libs.androidx.sqlite.bundled)
                api(libs.ktor.client.core)
                api(libs.ktor.client.java)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test-junit"))
            }
        }
    }
}
