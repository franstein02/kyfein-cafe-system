import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val geminiKey = (localProps.getProperty("GEMINI_API_KEY") ?: "").replace("\"", "")

android {
    namespace = "com.example.kyfein_frontend"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.kyfein_frontend"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Firebase & Supabase coordinates (matching Kyfein production/staging setup)
        buildConfigField(
            "String",
            "FIREBASE_RTDB_URL",
            "\"https://pml07-df81c-default-rtdb.asia-southeast1.firebasedatabase.app\""
        )
        buildConfigField(
            "String",
            "GOOGLE_WEB_CLIENT_ID",
            "\"454453816719-hndqgder90jt2lc82850bava0uf4sa45.apps.googleusercontent.com\""
        )
        buildConfigField(
            "String",
            "SUPABASE_URL",
            "\"https://psdeyhujegvaczqyozbz.supabase.co\""
        )
        buildConfigField(
            "String",
            "SUPABASE_KEY",
            "\"sb_publishable_-uzUI0ciD9S5VJTr-NHeCA_IWZb-eHe\""
        )
        buildConfigField(
            "String",
            "SUPABASE_BUCKET",
            "\"Storage\""
        )
        buildConfigField(
            "String",
            "DEFAULT_QR_ORDER_ORIGIN",
            "\"https://kasir.cafe-kyfein.com\""
        )
        buildConfigField(
            "String",
            "GEMINI_API_KEY",
            "\"$geminiKey\""
        )
    }

    androidResources {
        noCompress += "tflite"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    // Jetpack Compose BOM + Material 3
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // AndroidX Core / Lifecycle / Activity / Navigation / Security
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.1")

    // Firebase (RTDB, Auth, Messaging, In-App Messaging, Analytics)
    implementation(platform("com.google.firebase:firebase-bom:34.5.0"))
    implementation("com.google.firebase:firebase-database")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-inappmessaging-display")
    implementation("com.google.firebase:firebase-analytics")

    // Jetpack CameraX (In-App Live Camera for Selfie Absensi, Menu & QRIS Proof)
    val cameraxVersion = "1.4.2"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")

    // TensorFlow Lite (On-Device AI Stock Risk & Restock Prediction Model)
    implementation("org.tensorflow:tensorflow-lite:2.16.1")

    // Google Play Services (GPS Location & Google Sign-In)
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    // Networking (Supabase Storage REST) & Image Loading
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.code.gson:gson:2.11.0")

    // QR Code Generation (QR Meja & Print)
    implementation("com.google.zxing:core:3.5.3")

    // OpenStreetMap Interactive Location Picker (no Google Maps API key needed)
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    // BCrypt verification for existing Laragon/MySQL-migrated RTDB passwords
    implementation("org.mindrot:jbcrypt:0.4")

    // Unit Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
}
