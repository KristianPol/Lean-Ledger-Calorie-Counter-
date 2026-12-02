plugins { id("com.android.application") version "9.5.3" }

android {
    namespace = "local.caloriecounter"
    compileSdk = 36
    defaultConfig {
        applicationId = "local.caloriecounter"
        minSdk = 29
        targetSdk = 36
        versionCode = 20
        versionName = "0.20"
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

val copyLegal = tasks.register<Copy>("copyLegal") {
    from(rootProject.layout.projectDirectory) { include("PRIVACY.md", "TERMS.md", "THIRD_PARTY.md", "SECURITY.md") }
    into("src/main/assets") // generated, not committed
}
tasks.named("preBuild") { dependsOn(copyLegal) }
