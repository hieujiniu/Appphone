import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Chìa ký app nằm ngoài kho code; thiếu file này thì chỉ dựng được bản debug.
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "vn.kiwi"
    compileSdk = 35
    defaultConfig {
        applicationId = "vn.kiwi"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs {
        if (signing.isNotEmpty()) create("kiwi") {
            storeFile = rootProject.file(signing.getProperty("file"))
            storePassword = signing.getProperty("password")
            keyAlias = "kiwi"
            keyPassword = signing.getProperty("password")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("kiwi") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
