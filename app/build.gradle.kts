plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Which version the dropdown shows first. One word in VARIANT.txt at the project root.
val variantName: String = rootProject.file("VARIANT.txt").readText().trim().uppercase()
require(variantName in listOf("GLOBAL", "KOREA", "FLASH")) {
    "VARIANT.txt must contain GLOBAL, KOREA or FLASH (found: '$variantName')"
}

android {
    namespace = "com.pikazoo.project"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pikazoo.project"
        minSdk = 26
        targetSdk = 34
        versionCode = 47
        versionName = "4.7"
        buildConfigField("String", "DEFAULT_VERSION", "\"$variantName\"")
    }

    buildTypes {
        release {
            // Shizuku starts FileService by its class name, so shrinking is off.
            isMinifyEnabled = false
            // personal tool: sign with the debug key so the release APK installs directly
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        aidl = true
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.activity:activity-ktx:1.8.2")
    implementation("com.google.android.material:material:1.11.0")

    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
