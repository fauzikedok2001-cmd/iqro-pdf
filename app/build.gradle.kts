plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.iqro.pdf"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.iqro.pdf"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// Sengaja tanpa dependensi pihak ketiga: tidak ada iklan, tidak ada pelacak.
