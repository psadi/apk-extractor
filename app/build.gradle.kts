import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.psadi.apkswissknife"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.psadi.apkswissknife"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        create("release") {
            // Credentials can be injected via environment or Gradle properties; defaults keep
            // local builds and ColorOS sideloading working until repo secrets are provisioned.
            val signingProps = listOf(
                rootProject.file("keystore.properties"),
                rootProject.file("local.properties")
            ).mapNotNull { file ->
                if (file.exists()) Properties().apply { file.inputStream().use { load(it) } } else null
            }

            fun secret(name: String, fallback: String): String =
                System.getenv(name)
                    ?: providers.gradleProperty(name).orNull
                    ?: signingProps.firstNotNullOfOrNull { it.getProperty(name) }
                    ?: fallback

            storeFile = rootProject.file(secret("KEYSTORE_FILE", "keystore/release.keystore"))
            storePassword = secret("KEYSTORE_PASSWORD", "apkextractor123")
            keyAlias = secret("KEY_ALIAS", "apkextractor")
            keyPassword = secret("KEY_PASSWORD", "apkextractor123")
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.mockito.core)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
