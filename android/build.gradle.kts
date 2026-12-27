// The Android app: overpowered.you in a window of its own. The phone's browser draws the pages, so what
// changes on the site changes in the app at once, without a new version of the app.
plugins {
    id("com.android.application") version "9.4.0"
}

android {
    namespace = "you.overpowered.app"
    compileSdk = 36

    defaultConfig {
        // Phones and Google Play know the app by this name: with another one it is another app.
        applicationId = "you.overpowered.app"
        minSdk = 26 // Android 8
        targetSdk = 36
        // A phone installs an update only if its number is higher. The GitHub workflow counts it up.
        versionCode = providers.gradleProperty("appVersion").getOrElse("1").toInt()
        versionName = "1.$versionCode"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

dependencies {
    // Google's library for a site as an app (a "Trusted Web Activity").
    implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.8.0")
}
