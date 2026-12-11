plugins { id("com.android.application") version "9.5.3" }

android {
    namespace = "local.caloriecounter"
    compileSdk = 36
    defaultConfig {
        applicationId = "local.caloriecounter"
        minSdk = 29
        targetSdk = 36
        versionCode = 27
        versionName = "0.32"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The debug key on purpose: installed copies only accept updates signed with the same key.
            signingConfig = signingConfigs.getByName("debug")
        }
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
    from(rootProject.layout.projectDirectory) { include("PRIVACY.md", "TERMS.md", "THIRD_PARTY.md", "SECURITY.md", "CHANGELOG.md") }
    into("src/main/assets") // generated, not committed
}
tasks.named("preBuild") { dependsOn(copyLegal) }

// The installed app carries the built web UI, so it opens the same screens with no server.
val cleanWebAssets = tasks.register<Delete>("cleanWebAssets") {
    delete(layout.projectDirectory.dir("src/main/assets/www"))
}
val copyWeb = tasks.register<Copy>("copyWeb") {
    dependsOn(cleanWebAssets)
    from(rootProject.layout.projectDirectory.dir("web/dist"))
    into(layout.projectDirectory.dir("src/main/assets/www"))
    doFirst {
        val index = rootProject.layout.projectDirectory.file("web/dist/index.html").asFile
        check(index.exists()) { "Build the web UI first: cd web && npm run build" }
    }
}
tasks.named("preBuild") { dependsOn(copyWeb) }
