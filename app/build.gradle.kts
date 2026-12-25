plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.myagkov.whenthen"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.myagkov.whenthen"
        minSdk = 26
        targetSdk = 35
        // Карта має нативний код. Лише arm64, інакше APK був би вчетверо більшим.
        // Лише мови з власним перекладом: інакше бібліотеки «знають» решту, і Android
        // показував би мішанину замість англійської.
        resourceConfigurations += listOf("en", "uk", "cs", "de", "es", "fr", "it", "pl", "pt", "ro", "tr")
        ndk { abiFilters += "arm64-v8a" }
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.8.4"
    }

    signingConfigs {
        create("app") {
            // Старий ключ. Його видно всім, тому сам він нічого не доводить: CI перепідписує
            // APK справжнім ключем із GitHub Secrets (ci/sign.sh), а signing.lineage дозволяє
            // старим версіям оновитися на нього без перевстановлення.
            storeFile = file("whenthen.keystore")
            storePassword = "whenthen123"
            keyAlias = "whenthen"
            keyPassword = "whenthen123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("app")
        }
        debug {
            signingConfig = signingConfigs.getByName("app")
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.maplibre.gl:android-sdk:11.8.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
