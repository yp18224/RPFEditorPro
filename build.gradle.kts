plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.rpfeditor"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.rpfeditor"
        minSdk = 26
        targetSdk = 35
        versionCode = 120
        versionName = "0.7.95"
    }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
}
