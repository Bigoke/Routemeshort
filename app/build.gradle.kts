plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Houtenhuiz Development Studio release signing.
// The key is never stored in the repository: CI writes it from repository secrets.
val studioKeystore = System.getenv("HOUTENHUIZ_KEYSTORE") ?: "../signing/houtenhuiz-release.jks"
val studioStorePass = System.getenv("HOUTENHUIZ_STORE_PASSWORD") ?: ""
val studioKeyAlias = System.getenv("HOUTENHUIZ_KEY_ALIAS") ?: "houtenhuiz"
val studioKeyPass = System.getenv("HOUTENHUIZ_KEY_PASSWORD") ?: studioStorePass
val hasStudioKey = file(studioKeystore).exists() && studioStorePass.isNotEmpty()
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "za.co.houtenhuiz.routemeshort"
    compileSdk = 35

    // The ready-made scenic routes ship inside the app; the same file on GitHub keeps them up to date
    sourceSets["main"].assets.srcDir("../routes")

    defaultConfig {
        applicationId = "za.co.houtenhuiz.routemeshort"
        minSdk = 26
        targetSdk = 35
        versionCode = runNumber
        versionName = "1.8.$runNumber"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 32-bit PC processors exist in no phone this app can meet
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        resValue("string", "developer_name", "Houtenhuiz Development Studio")
    }

    signingConfigs {
        if (hasStudioKey) create("studio") {
            storeFile = file(studioKeystore)
            storePassword = studioStorePass
            keyAlias = studioKeyAlias
            keyPassword = studioKeyPass
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasStudioKey) signingConfigs.getByName("studio") else signingConfigs.getByName("debug")
        }
        debug {
            if (hasStudioKey) signingConfig = signingConfigs.getByName("studio")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.maplibre.gl:android-sdk:13.8.0")
    implementation("sh.calvin.reorderable:reorderable:2.4.0")

    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.car.app:app-testing:1.7.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.json:json:20240303")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
