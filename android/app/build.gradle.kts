plugins {
    id("com.android.application")
}

// Releases pass VERSION=1.2.3 and the signing key. Without them you get a build signed with a debug key.
val version = providers.environmentVariable("VERSION").getOrElse("0.2.0")
val keystore = providers.environmentVariable("KEYSTORE").orNull

android {
    namespace = "com.fba.betterzone"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.fba.betterzone"
        minSdk = 30   // Android 11, the oldest version the Fitbit Air works with
        targetSdk = 37
        versionName = version
        versionCode = version.split(".").map(String::toInt).let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "betterzone"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures.buildConfig = true
    dependenciesInfo.includeInApk = false
    packaging.resources.excludes += listOf("META-INF/**", "kotlin/**", "**/*.kotlin_*", "DebugProbesKt.bin")

    lint {
        warningsAsErrors = true
        textReport = true
        // English only, no AndroidX, and versions are updated on purpose rather than when a new one comes out.
        disable += listOf("SetTextI18n", "HardcodedText", "UseRequiresApi", "InlinedApi")
        disable += listOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable", "OldTargetApi")
    }
}

// The app itself uses nothing but Android and the Kotlin standard library.
dependencies {
    testImplementation("junit:junit:4.13.2")
}
