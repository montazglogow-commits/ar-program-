plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Stały klucz podpisywania (2.6): keystore i hasła NIGDY nie trafiają do repo.
// CI podaje je przez GitHub Secrets jako zmienne środowiskowe:
//   KASZMIR_KEYSTORE_FILE      - ścieżka do pliku .jks (workflow dekoduje go z sekretu base64)
//   KASZMIR_KEYSTORE_PASSWORD  - hasło keystore'a
//   KASZMIR_KEY_ALIAS          - alias klucza
//   KASZMIR_KEY_PASSWORD       - hasło klucza
// Bez tych zmiennych build działa jak dawniej (debug = klucz debug, release = bez podpisu),
// więc lokalny build i testy nie wymagają klucza.
val keystoreFilePath = System.getenv("KASZMIR_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
val keystorePassword = System.getenv("KASZMIR_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val keyAliasName = System.getenv("KASZMIR_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val keyPassword = System.getenv("KASZMIR_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasStableKey = keystoreFilePath != null && keystorePassword != null &&
    keyAliasName != null && keyPassword != null && file(keystoreFilePath).isFile

android {
    namespace = "pl.kaszmirmeble.ar"
    compileSdk = 34

    defaultConfig {
        applicationId = "pl.kaszmirmeble.ar"
        minSdk = 24
        targetSdk = 34
        versionCode = 13
        versionName = "2.6"
    }

    signingConfigs {
        if (hasStableKey) {
            create("stable") {
                storeFile = file(keystoreFilePath!!)
                storePassword = keystorePassword
                keyAlias = keyAliasName
                keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Ten sam stały podpis co release: aktualizacje instalują się na poprzednią
            // wersję bez odinstalowywania i bez utraty folderów pomiarów.
            if (hasStableKey) signingConfig = signingConfigs.getByName("stable")
        }
        release {
            isMinifyEnabled = false
            if (hasStableKey) signingConfig = signingConfigs.getByName("stable")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.google.ar:core:1.48.0")
    testImplementation("junit:junit:4.12")
}
