plugins { id("com.android.application") }

android {
    namespace = "nl.demoflix"
    compileSdk = 37
    defaultConfig { applicationId = "nl.demoflix"; minSdk = 28; targetSdk = 34; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
