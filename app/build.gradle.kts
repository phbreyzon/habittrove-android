plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Version is taken from VERSION_NAME / VERSION_CODE when set (CI release
// builds pass these from the pushed tag). Otherwise the latest git tag is
// used, falling back to 0.1.0 when git is unavailable. versionCode is
// derived from the name as major*10000 + minor*100 + patch so it grows with
// semantic version bumps.
val projectVersionName: String = System.getenv("VERSION_NAME")
    ?: run {
        val process = try {
            ProcessBuilder("git", "describe", "--tags", "--abbrev=0")
                .directory(rootDir)
                .start()
        } catch (_: Exception) {
            null
        }
        if (process != null) {
            val out = process.inputStream.bufferedReader().use { it.readText().trim() }
            process.waitFor()
            if (process.exitValue() == 0 && out.startsWith("v")) out.removePrefix("v") else null
        } else {
            null
        }
    }
    ?: "0.1.0"

val projectVersionCode: Int = System.getenv("VERSION_CODE")?.toIntOrNull()
    ?: projectVersionName.split(".").let { parts ->
        (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 10000 +
            (parts.getOrNull(1)?.toIntOrNull() ?: 0) * 100 +
            (parts.getOrNull(2)?.substringBefore('-')?.toIntOrNull() ?: 0)
    }

android {
    namespace = "dev.mrf.habittrove"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "dev.mrf.habittrove"
        minSdk = 26
        targetSdk = 35
        versionCode = projectVersionCode
        versionName = projectVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            // The signing keystore can be injected via environment (CI decodes
            // it from an Actions secret). When unset, the default Android debug
            // keystore is used, so local builds work unchanged.
            val keystorePath = System.getenv("HABITTROVE_KEYSTORE") ?: return@getByName
            storeFile = file(keystorePath)
            storePassword = System.getenv("HABITTROVE_KEYSTORE_PASSWORD") ?: "android"
            keyAlias = System.getenv("HABITTROVE_KEYSTORE_ALIAS") ?: "androiddebugkey"
            keyPassword = System.getenv("HABITTROVE_KEYSTORE_KEY_PASSWORD") ?: storePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.paho.mqtt)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
