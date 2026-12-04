plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// versionCode = liczba commitów na HEAD, liczona tak samo lokalnie i w GitHub Actions.
// Każdy push na main daje więc wyższy numer, a aplikacja porównuje go z tagiem releasu v<versionCode>.
val gitCommitCount: Int = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
        .standardOutput.asText.get().trim().toInt()
}.getOrElse {
    logger.warn("versionCode: nie udało się policzyć commitów (git w PATH?), używam 1")
    1
}

android {
    namespace = "local.ytmlite"
    compileSdk = 36

    signingConfigs {
        // W CI podpisujemy tym samym kluczem debug co na tym PC (sekret DEBUG_KEYSTORE_B64),
        // żeby APK z GitHuba instalował się jako aktualizacja obecnej aplikacji. Lokalnie bez zmian.
        getByName("debug") {
            providers.environmentVariable("CI_DEBUG_KEYSTORE").orNull?.let { storeFile = file(it) }
        }
    }

    defaultConfig {
        applicationId = (project.findProperty("appId") as String?) ?: "com.maxmpz.audioplayer" // nazwa pakietu z kategorią "Muzyka i audio" w Sklepie Play -> launcher Nothing daje Rozrywkę
        manifestPlaceholders["appLabel"] = (project.findProperty("appLabel") as String?) ?: "Muzyka"
        minSdk = 26
        targetSdk = 36
        versionCode = gitCommitCount
        versionName = "1.$gitCommitCount"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isReturnDefaultValues = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.media3:media3-exoplayer:1.9.0")
    implementation("androidx.media3:media3-session:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
