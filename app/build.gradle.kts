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
        versionCode = 14
        versionName = "1.6.1"
    }

    // A fixed signing key kept in the repository, so every build is signed the same way and a new
    // build installs over the old one (keeping its settings). This is a personal build key, not a
    // store key: keep the repository private.
    signingConfigs {
        getByName("debug") {
            storeFile = file("colourwash.keystore")
            storePassword = "colourwash"
            keyAlias = "colourwash"
            keyPassword = "colourwash"
        }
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
