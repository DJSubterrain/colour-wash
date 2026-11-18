plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.colorwash"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.colorwash"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// No third-party dependencies: the app only uses the Android framework.
