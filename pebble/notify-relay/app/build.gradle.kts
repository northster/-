plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.northster.pebblerelay"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.northster.pebblerelay"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        // Sideloaded personal tool: no Play Store target-SDK / locale nags.
        disable += setOf("OldTargetApi", "ExpiredTargetSdkVersion", "MissingTranslation")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // No AndroidX: the app only uses framework APIs (keeps the APK tiny).
    testImplementation("junit:junit:4.13.2")
}
