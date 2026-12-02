plugins { id("com.android.application") version "9.5.3" }

android {
    namespace = "local.caloriecounter"
    compileSdk = 36
    defaultConfig {
        applicationId = "local.caloriecounter"
        minSdk = 29
        targetSdk = 36
        versionCode = 18
        versionName = "0.18"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("com.google.android.material:material:1.14.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
