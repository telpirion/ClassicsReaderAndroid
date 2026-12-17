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

    kotlin {
        jvmToolchain(24)
    }

    lint {
        targetSdk = 37
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    // Used by legacy ReadingViewModel until Phase 6 migrates reading positions to DataStore.
    implementation(libs.androidx.preference.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kxml2)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.mockk.android)
}
