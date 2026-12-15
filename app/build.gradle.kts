import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// --- Mode Spotify (App Remote SDK) -------------------------------------------------------------
// The SDK isn't on Maven: drop Spotify's spotify-app-remote-release-*.aar into app/libs/.
// Without it the app still builds, using a stub that shows the setup guide instead.
val spotifyAar: File? = file("libs").listFiles()
    ?.firstOrNull { it.name.startsWith("spotify-app-remote") && it.extension == "aar" }
fun localProp(name: String): String? = rootProject.file("local.properties").takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }.getProperty(name)
}
// Client ID from the Spotify Developer Dashboard: SPOTIFY_CLIENT_ID=... in local.properties (never committed).
val spotifyClientId: String = (localProp("SPOTIFY_CLIENT_ID") ?: findProperty("SPOTIFY_CLIENT_ID") as String? ?: "").trim()

android {
    namespace = "dev.kyeq.poc"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.kyeq.poc"
        minSdk = 29
        targetSdk = 35
        versionCode = 9
        versionName = "0.6.0-usb-mixer"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyClientId\"")
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", "\"kyeq://spotify-callback\"")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    sourceSets["main"].java.srcDir(if (spotifyAar != null) "src/spotify/java" else "src/spotifyStub/java")
    testOptions.unitTests.all { it.systemProperty("java.io.tmpdir", "D:/kyEQ-build/tmp") }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    if (spotifyAar != null) {
        implementation(files(spotifyAar))
        implementation("com.google.code.gson:gson:2.11.0") // required by App Remote
    }
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

