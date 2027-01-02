plugins {
    id("com.android.application")
}

android {
    namespace = "com.zerkso.openworld"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.zerkso.openworld"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    signingConfigs {
        // Stable debug signing, same committed debug keystore as Zerkso AI,
        // so every build has the same certificate (installable updates).
        getByName("debug") {
            storeFile = file("../../android-app/app/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Keep the game HTML uncompressed so WebView asset loading stays simple.
    androidResources {
        noCompress += "html"
    }
}
