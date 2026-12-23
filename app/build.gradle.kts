import java.util.Properties

plugins {
    id("com.android.application")
}

// Releases are signed with a private key that is not in the repository. Without it,
// assembleRelease still works and produces an unsigned APK; assembleDebug needs no setup.
val signingFile = rootProject.file("signing/keystore.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { load(it) } }

android {
    namespace = "com.lichee.panels"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lichee.panels"
        minSdk = 29
        targetSdk = 36
        versionCode = 6
        versionName = "0.3.3"
    }

    signingConfigs {
        if (signingFile.exists()) create("release") {
            storeFile = rootProject.file("signing/lichee.p12")
            storePassword = signing.getProperty("password")
            keyAlias = "lichee"
            keyPassword = signing.getProperty("password")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
