plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.ericmschmidt.classicsreader.reader"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }

    kotlin {
        jvmToolchain(24)
    }

    lint {
        targetSdk = 37
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    api(project(":shared:core"))
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.serialization.json)
    // Used by legacy ReadingViewModel (frozen :views) and one-time legacy progress migration.
    implementation(libs.androidx.preference.ktx)
    api(libs.readium.shared)
    api(libs.readium.streamer)
    api(libs.readium.navigator)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kxml2)
    testImplementation(libs.kotlinx.serialization.json)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.mockk.android)
}
