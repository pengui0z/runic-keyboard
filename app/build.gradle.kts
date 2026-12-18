plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.futhorc.keyboard"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.futhorc.keyboard"
        minSdk = 26
        targetSdk = 34
        versionCode = 38
        versionName = "1.36"
    }

    signingConfigs {
        // Separate identity so the public APK installs beside the developer
        // build instead of updating it.
        create("public") {
            storeFile = file("public-keystore.jks")
            storePassword = "runicpublic"
            keyAlias = "runic"
            keyPassword = "runicpublic"
        }
    }

    buildTypes {
        debug {
            // Developer build keeps the uploaded wallpaper and the rune pad.
            buildConfigField("boolean", "PUBLIC_BUILD", "false")
        }
        // F-Droid builds this type from a checkout with no keystore, so it
        // stays unsigned for F-Droid to sign itself. Locally it uses the same
        // public identity and key as the "public" build below.
        release {
            applicationIdSuffix = ".public"
            versionNameSuffix = "-public"
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = if (file("public-keystore.jks").isFile) {
                signingConfigs.getByName("public")
            } else {
                null
            }
            buildConfigField("boolean", "PUBLIC_BUILD", "true")
        }
        // Public, stripped build: new package suffix and signing key, no
        // personal wallpaper, no rune pad, no test field — only activation
        // instructions and the keyboard.
        create("public") {
            applicationIdSuffix = ".public"
            versionNameSuffix = "-public"
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("public")
            buildConfigField("boolean", "PUBLIC_BUILD", "true")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    // The bundled runic font must never be compressed/renamed by the packager.
    androidResources {
        noCompress += "ttf"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
