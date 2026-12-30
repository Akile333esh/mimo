plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "gg.neighbor.musedive.wear"
    compileSdk = 36
    sourceSets["main"].res.srcDir(rootProject.file("branding/res"))

    defaultConfig {
        // Data Layer requires the handheld and watch packages and certificates to match.
        applicationId = "gg.neighbor.musedive"
        minSdk = 30
        targetSdk = 36
        versionCode = 103
        versionName = "0.1.3"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":wear-protocol"))
    implementation(libs.play.services.wearable)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.wear.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
}
