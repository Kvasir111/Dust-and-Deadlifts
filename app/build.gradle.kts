import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
val signingFile = rootProject.file("keystore.properties")
val releaseKeys = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { load(it) } }
val isPreviewBuild = providers.gradleProperty("previewBuild").orNull == "true"
android {
    namespace = "com.aft.tracker"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = if (isPreviewBuild) "com.aft.tracker.preview" else "com.aft.tracker"
        resValue("string", "app_name", if (isPreviewBuild) "Dust & Deadlifts (Preview)" else "Dust & Deadlifts")
        resValue("string", "launcher_name", "Dust & DL")
        minSdk = 26
        targetSdk = 37
        versionCode = 12
        versionName = "0.9.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (signingFile.exists()) create("distribution") {
            storeFile = rootProject.file(requireNotNull(releaseKeys.getProperty("storeFile")) { "Missing storeFile in keystore.properties" })
            storePassword = requireNotNull(releaseKeys.getProperty("storePassword"))
            keyAlias = requireNotNull(releaseKeys.getProperty("keyAlias"))
            keyPassword = requireNotNull(releaseKeys.getProperty("keyPassword"))
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            // Libraries ship their own keep rules; the app uses no reflection of its own.
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (signingFile.exists()) signingConfig = signingConfigs.getByName("distribution")
        }
    }
    buildFeatures { compose = true; buildConfig = true; resValues = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("androidx.work:work-runtime:2.12.0")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
