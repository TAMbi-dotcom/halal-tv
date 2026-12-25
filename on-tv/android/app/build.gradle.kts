plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.couchtv.ontv"
    compileSdk = 34
    defaultConfig {
        applicationId = "org.halaltv.tv"   // Halal TV's own id (the code keeps couch-tv's namespace)
        minSdk = 23          // Android 6.0. Wireless debugging pairing needs Android 11+ on the TV.
        targetSdk = 34
        versionCode = 30          // Halal TV 0.3.0 (0.2.0 was 20, 0.1.0 was 13)
        versionName = "0.3.0"
        // Whose GitHub releases Home settings, Updates offers: -PupdateRepo=owner/name for a fork with
        // releases of its own, -PupdateRepo= (empty) for none. Update.kt checks the format.
        val updateRepo = (project.findProperty("updateRepo") as String? ?: "TAMbi-dotcom/halal-tv").trim()
        buildConfigField("String", "UPDATE_REPO", "\"" + updateRepo.filter { it.isLetterOrDigit() || it in "/._-" } + "\"")
    }
    buildFeatures { buildConfig = true }
    // Test builds: when COUCHTV_KEYSTORE names a keystore (a debug-style key, alias androiddebugkey,
    // password android), release builds are signed with it, so one test build can update the last (#4).
    val fixedKey = System.getenv("COUCHTV_KEYSTORE")?.let { file(it) }?.takeIf { it.isFile }
    signingConfigs {
        if (fixedKey != null) create("fixed") {
            storeFile = fixedKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release {
            // Not minified: libadb, Conscrypt and BouncyCastle use reflection, and the size saving is small.
            isMinifyEnabled = false
            // Signed with the local debug key so it installs without a keystore. Use your own key to publish.
            signingConfig = signingConfigs.findByName("fixed") ?: signingConfigs.getByName("debug")
        }
        // assembleWatch: the release plus the Home button watch as an accessibility service (src/watch), for a
        // computer to install. The plain release has none, so Google Play Protect lets people install it.
        create("watch") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        // BouncyCastle's post-quantum tables (1.2 MB) are never used: it only makes the ADB certificate
        resources { excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/*.kotlin_module", "org/bouncycastle/pqc/**", "org/bouncycastle/x509/**") }
        // One file for every TV: the native libraries go in compressed (Android unpacks only this TV's own set),
        // and there is no 64 bit Intel TV
        jniLibs { useLegacyPackaging = true; excludes += setOf("**/x86_64/**") }
    }
}

dependencies {
    // HTTP + WebSocket server (Apache 2.0 / BSD).
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("org.nanohttpd:nanohttpd-websocket:2.3.1")
    // ADB client that runs on Android: plain TCP (5555), TLS, and wireless-debugging pairing (Apache 2.0 or GPL 3).
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    // TLS 1.3 for wireless debugging on every Android version, without hidden-API tricks.
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    // Makes the self-signed certificate the ADB TLS handshake needs.
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
    // Unit tests for the plain Kotlin rules (KeepMergeTest), run with testDebugUnitTest (EPL 1.0).
    testImplementation("junit:junit:4.13.2")
    // A real org.json for the tests that read and build JSON (AskWireTest): Android's own copy is only a stub on a computer (JSON licence).
    testImplementation("org.json:json:20240303")
}

// The phone remote and the TV home are built elsewhere in the repo. Copy them in before every build.
// Order: -PremoteDist=..., then the repo layout (on-tv/ next to remote/), then a staging copy in ../repo.
val repoRoot = listOf(file("../../.."), file("../../../repo")).firstOrNull { File(it, "remote/dist/index.html").isFile } ?: file("../../..")
val remoteDist = (project.findProperty("remoteDist") as String?)?.let { file(it) } ?: File(repoRoot, "remote/dist")
val tvHomeWeb = (project.findProperty("tvHomeWeb") as String?)?.let { file(it) } ?: File(repoRoot, "tv-home/web")

val copyWeb by tasks.registering(Copy::class) {
    description = "Copies the phone remote, the TV home page and the on-TV web files into assets."
    into(layout.projectDirectory.dir("src/main/assets/www"))
    from(remoteDist) { into("remote") }
    // Halal TV shows its own scenes (backgrounds/halal). Left out, 20 MB: the 4K copies (home.hi_res is off
    // here, Store.publicConfig) and couch-tv's five night scenes, which take no turns. The Classic look's
    // photos stay.
    from(tvHomeWeb) { into("tv"); exclude("mock.js", "backgrounds/*@2x.*", "backgrounds/scene-*", "backgrounds/CREDITS-*") }
    from(file("../../web")) { into("ontv") }
    from(file("../../clean")) { into("clean") }   // Halal TV: box cleaning lists (scripts/gen-clean-index.py)
    doFirst {
        if (!File(remoteDist, "index.html").isFile) throw GradleException("No phone remote build at $remoteDist. Run npm run build in remote/ first.")
        if (!File(tvHomeWeb, "index.html").isFile) throw GradleException("No TV home page at $tvHomeWeb.")
        delete(layout.projectDirectory.dir("src/main/assets/www"))
    }
}
tasks.named("preBuild") { dependsOn(copyWeb) }
