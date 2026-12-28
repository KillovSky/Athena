plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
}

// Assinatura de release opcional, preenchida pelo CI quando os segredos existem.
val releaseKeystore: String? = System.getenv("ATHENA_KEYSTORE")?.takeIf { it.isNotEmpty() }

android {
    namespace = "com.killovsky.athena"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.killovsky.athena"
        minSdk = 23
        targetSdk = 35
        versionCode = 5
        versionName = "2.0.0"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("ATHENA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ATHENA_KEY_ALIAS")
                keyPassword = System.getenv("ATHENA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}

// O app usa apenas o framework do Android e a biblioteca padrão do Kotlin.
dependencies {
    testImplementation(libs.junit)
}
