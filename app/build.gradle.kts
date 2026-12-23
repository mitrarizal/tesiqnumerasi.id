plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.tesiqnumerasi.id"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tesiqnumerasi.id"
        minSdk = 24
        targetSdk = 36
        // Jika com.tesiqnumerasi.id aplikasi BARU di Play Console, pakai 1.
        // Jika menimpa rilis lama, WAJIB lebih besar dari versionCode sebelumnya.
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_FILE_PATH")
                ?.trim()
                .orEmpty()
                .ifEmpty { "keystore.jks" }
            val keystoreFile = file(keystorePath)
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")?.trim()
                keyAlias = System.getenv("KEY_ALIAS")?.trim()
                keyPassword = System.getenv("KEY_PASSWORD")?.trim()
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        getByName("debug") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.core:core:1.15.0")
    implementation("com.google.android.material:material:1.12.0")

    // Wajib eksplisit untuk ProcessLifecycleOwner & DefaultLifecycleObserver (App Open Ad)
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")

    // Google Mobile Ads SDK & UMP Consent SDK (cek rilis patch terbaru sebelum rilis 2027)
    implementation("com.google.android.gms:play-services-ads:24.2.0")
    implementation("com.google.android.ump:user-messaging-platform:3.1.0")

    // Firebase Analytics (sesuaikan package_name di google-services.json)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-analytics")
}
