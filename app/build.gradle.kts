import java.io.File
import java.util.Base64
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * Signature stable : le même keystore à chaque build, sinon l'installation
 * par-dessus l'ancienne version échoue et l'auto-update est mort.
 * Les mots de passe viennent de l'environnement en CI, des fichiers locaux sinon.
 */
fun secretFromFiles(key: String): String? {
    val candidates = listOf(
        File("/root/.secrets/keystores-android/plan3d-keystore.env"),
        File("/root/.secrets/keystores-android/passwords.env"),
    )
    for (file in candidates) {
        if (!file.exists()) continue
        val props = Properties()
        file.inputStream().use { props.load(it) }
        val value = props.getProperty(key) ?: props.getProperty(key.replaceFirst("PLAN3D_", ""))
        if (!value.isNullOrBlank()) return value
    }
    return null
}

val storePassword: String? = System.getenv("PLAN3D_KEYSTORE_PASSWORD")
    ?: secretFromFiles("PLAN3D_KEYSTORE_PASSWORD")
val keyAliasValue: String = System.getenv("PLAN3D_KEY_ALIAS")?.takeIf { it.isNotBlank() }
    ?: "plan3d"
val keyPasswordValue: String? = System.getenv("PLAN3D_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: storePassword

val keystoreFile: File? = run {
    val local = File("/root/.secrets/keystores-android/plan3d-release.keystore")
    val b64 = System.getenv("PLAN3D_KEYSTORE_B64")
    when {
        !b64.isNullOrBlank() -> {
            val target = File(
                System.getenv("RUNNER_TEMP") ?: System.getProperty("java.io.tmpdir"),
                "plan3d-release.keystore"
            )
            target.writeBytes(Base64.getDecoder().decode(b64))
            target
        }
        local.exists() -> local
        else -> null
    }
}

android {
    namespace = "fr.fh.plan3d"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.fh.plan3d"
        minSdk = 24
        targetSdk = 35
        versionCode = 3
        versionName = "1.0.2"
        resourceConfigurations += listOf("fr")
        ndk {
            // Waydroid d'ARGOS est x86_64 : garder l'ABI pour les tests locaux.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        if (keystoreFile != null && storePassword != null) {
            create("release") {
                storeFile = keystoreFile
                storePassword = this@Build_gradle.storePassword
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // ARCore : suivi de mouvement, plans, profondeur (Depth / Raw Depth)
    implementation("com.google.ar:core:1.58.0")

    // Téléchargement de l'APK par l'auto-update in-app
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
