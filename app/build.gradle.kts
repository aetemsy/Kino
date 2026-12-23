import java.util.Properties

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
}

// Optional personal signing key, never committed. Android only installs updates signed with the same key.
val keystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}

android {
    namespace = "app.kino"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.kino"
        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
    }
    androidResources { localeFilters += listOf("en", "de") }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    signingConfigs {
        if (keystore.isNotEmpty()) create("personal") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("personal") }
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxHeapSize = "3g"; it.systemProperty("roborazzi.test.record", "true") }
    }
    lint { warningsAsErrors = false }
}

dependencies {
    implementation(project(":server"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.compose)
    implementation(libs.graphics.shapes)
    implementation(libs.zxing)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.test)
    debugImplementation(libs.compose.test.manifest)
}
