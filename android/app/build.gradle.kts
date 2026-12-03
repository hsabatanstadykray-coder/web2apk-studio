plugins { id("com.android.application") }

android {
    namespace = "com.web2apk.studio"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.web2apk.studio"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
}
