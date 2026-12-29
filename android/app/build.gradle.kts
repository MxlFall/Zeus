plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

import java.util.Properties
import java.io.File

// Carrega propriedades de signing de local.properties (nao commitado)
val localProperties = Properties()
val localPropertiesFile = File(rootDir, "local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { localProperties.load(it) }
}

android {
    namespace = "com.zeus.filemanager"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zeus.filemanager"
        minSdk = 32
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("release") {
            val keystorePath = localProperties.getProperty("ZEUS_KEYSTORE_PATH")
                ?: System.getenv("ZEUS_KEYSTORE_PATH")
            val keystorePassword = localProperties.getProperty("ZEUS_KEYSTORE_PASSWORD")
                ?: System.getenv("ZEUS_KEYSTORE_PASSWORD")
            val keyAlias = localProperties.getProperty("ZEUS_KEY_ALIAS")
                ?: System.getenv("ZEUS_KEY_ALIAS")
            val keyPassword = localProperties.getProperty("ZEUS_KEY_PASSWORD")
                ?: System.getenv("ZEUS_KEY_PASSWORD")

            if (keystorePath != null && keystorePassword != null && keyAlias != null) {
                storeFile = File(keystorePath)
                storePassword = keystorePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword ?: keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Usa signingConfig release se as propriedades estiverem configuradas
            val keystorePath = localProperties.getProperty("ZEUS_KEYSTORE_PATH")
                ?: System.getenv("ZEUS_KEYSTORE_PATH")
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        viewBinding = true
    }
    packaging {
        resources {
            pickFirsts.addAll(listOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
            ))
            excludes.addAll(listOf(
                "META-INF/INDEX.LIST",
                "META-INF/*.SF",
                "META-INF/*.DSA",
                "META-INF/*.RSA",
            ))
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("org.apache.ftpserver:ftpserver-core:1.2.0")
    implementation("commons-net:commons-net:3.10.0")
    implementation("com.jcraft:jsch:0.1.55")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.github.junrar:junrar:7.5.5")
}
