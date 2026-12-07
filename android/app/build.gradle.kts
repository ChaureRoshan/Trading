plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android { namespace = "in.chaure.trading"; compileSdk = 35
 defaultConfig { applicationId = "in.chaure.trading"; minSdk = 26; targetSdk = 35; versionCode = 3; versionName = "0.3.0" }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.squareup.okhttp3:okhttp:4.12.0"); implementation("com.google.protobuf:protobuf-javalite:4.29.3"); implementation("androidx.activity:activity-compose:1.10.1"); implementation(platform("androidx.compose:compose-bom:2025.02.00")); implementation("androidx.compose.material3:material3"); implementation("androidx.compose.foundation:foundation"); implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0") }
