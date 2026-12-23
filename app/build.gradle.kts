plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val defaultKeystore = rootProject.file("keystore/debugsigned.jks")
val envKeystorePath = System.getenv("PIXELSTUDIO_KEYSTORE_FILE")?.trim().orEmpty()
val envKeystorePassword = System.getenv("PIXELSTUDIO_KEYSTORE_PASSWORD")?.trim().orEmpty()
val envKeyAlias = System.getenv("PIXELSTUDIO_KEY_ALIAS")?.trim().orEmpty()
val envKeyPassword = System.getenv("PIXELSTUDIO_KEY_PASSWORD")?.trim().orEmpty()
val releaseKeystoreFile: File? = when {
    envKeystorePath.isNotEmpty() && File(envKeystorePath).exists() -> File(envKeystorePath)
    defaultKeystore.exists() -> defaultKeystore
    else -> null
}

android {
    namespace = "ir.pixelstudio.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "ir.pixelstudio.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 4
        versionName = "2.0.0"
    }

    signingConfigs {
        // Local development key. The old v1 key is kept untouched when present so v1.0.2
        // installs can be upgraded in place. This key is never committed.
        if (defaultKeystore.exists()) {
            create("debugsigned") {
                storeFile = defaultKeystore
                storePassword = "pixelstudio"
                keyAlias = "pixelstudio"
                keyPassword = "pixelstudio"
            }
        }
        if (releaseKeystoreFile != null && envKeystorePath.isNotEmpty() && envKeystorePassword.isNotEmpty() && envKeyAlias.isNotEmpty()) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = envKeystorePassword
                keyAlias = envKeyAlias
                keyPassword = envKeyPassword.ifEmpty { envKeystorePassword }
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            // Prefer the CI-provided key, then the local old v1 key, then debug signing so a
            // clean clone still builds. A differently signed APK cannot update a v1.0.2 install.
            signingConfig = when {
                signingConfigs.findByName("release") != null -> signingConfigs.getByName("release")
                signingConfigs.findByName("debugsigned") != null -> signingConfigs.getByName("debugsigned")
                else -> signingConfigs.getByName("debug")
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
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    androidResources {
        // sherpa-onnx reads asset models with AAsset_getBuffer, which only works for
        // uncompressed assets. Keep the bundled voice model and its tokens uncompressed.
        noCompress += listOf("onnx", "txt")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-text-google-fonts")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // sherpa-onnx 2.0.4 Android runtime (Apache-2.0). k2-fsa publishes it only as a GitHub
    // release asset, not on Maven Central, so the AAR is kept in app/libs/.
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
