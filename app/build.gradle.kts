import java.io.FileInputStream
import java.net.URI
import java.util.Properties

// ── Build-time config from secrets.properties (git-ignored) ─────────────────
// Only values that are SAFE to ship inside the APK belong here. Server-side
// secrets (Telegram bot token, Cloudinary secret, …) must never be added.
val secretProperties = Properties()
val secretPropertiesFile = rootProject.file("secrets.properties")
if (secretPropertiesFile.exists()) {
    FileInputStream(secretPropertiesFile).use { secretProperties.load(it) }
} else {
    println("⚠️ Warning: secrets.properties file not found!")
}

fun secret(key: String): String = secretProperties.getProperty(key, "").trim()

// Letty (beta): internal test builds. LETTY_BETA=true adds the Letty screens and builds llama.cpp
// (needs the NDK + CMake 3.22.1 from the SDK Manager). LETTY_PUBLIC_KEY = base64 Ed25519 public key
// that signs the Letty manifest (ConfessModel p0_keys.py) — public, safe to ship.
val lettyBeta = secret("LETTY_BETA") == "true"

if (secret("CERT_PINS").isEmpty()) {
    println("⚠️ Warning: CERT_PINS is empty — release builds will NOT pin the API certificate.")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)   // crash reports + Release Monitoring (uploads the R8 mapping)
    alias(libs.plugins.firebase.perf)          // network request timings
}

android {
    namespace = "in.mohammad.ramiz.confess"
    compileSdk = 36

    defaultConfig {
        applicationId = "in.mohammad.ramiz.confess"
        minSdk = 31
        targetSdk = 36
        versionCode = 30
        versionName = "6.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Google Sign-In (OAuth Web client id — the server verifies tokens against it)
        buildConfigField("String", "WEB_CLIENT_ID", "\"${secret("WEB_CLIENT_ID")}\"")
        // v3 server (Postgres). Must end with "/". Routes live under api/v2/.
        buildConfigField("String", "SERVER_URL", "\"${secret("SERVER_URL")}\"")
        // Reset-email links (https://<server>/reset-password) open in the app.
        manifestPlaceholders["serverHost"] = URI(secret("SERVER_URL").ifEmpty { "https://localhost/" }).host ?: "localhost"
        buildConfigField("String", "BACKUP_URL", "\"${secret("BACKUP_URL")}\"")
        // Sent as x-api-key. Identifies the app; it is NOT a secret (it ships in the APK).
        buildConfigField("String", "CLIENT_API", "\"${secret("CLIENT_API")}\"")

        // ── Security (see SECURITY.md) ──────────────────────────────────────
        // TLS certificate pins for SERVER_URL / BACKUP_URL: "sha256/…=,sha256/…=" (≥ 2, one backup).
        buildConfigField("String", "CERT_PINS", "\"${secret("CERT_PINS")}\"")
        // Debug builds only: skip pinning so you can inspect your own traffic with a proxy.
        buildConfigField("boolean", "DEBUG_ALLOW_PROXY", secret("DEBUG_ALLOW_PROXY").ifEmpty { "false" })
        // Google Cloud project number with the Play Integrity API enabled (0 = off).
        buildConfigField("long", "CLOUD_PROJECT_NUMBER", "${secret("CLOUD_PROJECT_NUMBER").ifEmpty { "0" }}L")
        // SHA-256 of the certificate(s) allowed to sign this app (Play app-signing key, upload key).
        buildConfigField("String", "SIGNING_CERT_SHA256", "\"${secret("SIGNING_CERT_SHA256")}\"")

        // GIPHY (GIF picker). The app calls GIPHY directly; only the chosen GIF's id reaches our server.
        buildConfigField("String", "GIPHY_API_KEY", "\"${secret("GIPHY_API_KEY")}\"")

        // Letty (beta)
        buildConfigField("boolean", "LETTY_BETA", lettyBeta.toString())
        buildConfigField("String", "LETTY_PUBLIC_KEY", "\"${secret("LETTY_PUBLIC_KEY")}\"")
        if (lettyBeta) {
            ndk { abiFilters += "arm64-v8a" }
            externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_shared") } }
        }
    }

    buildTypes {
        debug {
            // Settings → System → Languages: en-XA (long, accented) and ar-XB (right-to-left) show
            // any text still in plain English, cut off or laid out the wrong way.
            isPseudoLocalesEnabled = true
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    lint {
        // Translations are filled by scripts/translate_strings.py; a string it leaves out falls back to
        // English on purpose, so a missing one is a warning, not a build error.
        warning += "MissingTranslation"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    // Build-time leftovers inside libraries that the app never reads
    packaging { resources { excludes += setOf("**/*.proto", "DebugProbesKt.bin") } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    if (lettyBeta) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
        secret("LETTY_NDK_VERSION").takeIf { it.isNotEmpty() }?.let { ndkVersion = it }
        secret("LETTY_NDK_PATH").takeIf { it.isNotEmpty() }?.let { ndkPath = it }
        // llama.cpp loads its CPU variant libs from nativeLibraryDir, so they must be extracted
        packaging {
            jniLibs {
                useLegacyPackaging = true
                // llama.cpp ships its CPU code in 7 versions and loads the best one it finds. The three
                // ARMv9 ones are left out to save space: those phones use the armv8.6 one (dotprod, fp16,
                // i8mm). Delete this line to bring them back.
                excludes += "**/libggml-cpu-android_armv9*.so"
            }
        }
    }
}

dependencies {
    // AndroidX + Material
    implementation(libs.appcompat)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    implementation(libs.core.splashscreen)
    implementation(libs.recyclerview)
    implementation(libs.androidx.browser)
    implementation(libs.camera.core)                // Conmoji selfie (front camera)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.face)                 // Conmoji selfie: face outlines. The model lives in Play services, not in the APK
    implementation(libs.swiperefreshlayout)
    implementation(libs.viewpager2)                // Home: swipe between Feed · Books · Me
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.material)
    implementation(libs.play.integrity)
    implementation(libs.play.app.update)           // "Update available" popup + Settings → Check for updates
    implementation(libs.play.review)               // Rate Confess (Google Play in-app review)
    implementation(libs.install.referrer)          // Share with friends: the invite code a friend's card installed us with
    implementation(libs.maplibre)                  // Confess Map (open-source maps, our own style, no API key)
    implementation(libs.tink.android)              // DMs: X25519 / Ed25519 (end-to-end encryption)

    // Sign-in + unlock
    implementation(libs.credentials.core)
    implementation(libs.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.biometric)

    // Networking
    implementation(libs.retrofit)
    implementation(libs.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.logging.interceptor)   // attached only in debug builds (ApiClient)

    // Images / loading skeletons
    implementation(libs.glide.core)
    annotationProcessor(libs.glide.compiler)
    implementation(libs.shimmer)

    // Firebase: push (FCM) + Google Analytics (core/Analytics — counts only: no ad ID, no user id,
    // no confession text, alias, search words or location; off switch in Settings → Lock & privacy)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.perf)
    // Translate confessions on the phone (language packs download on first use)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)

    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}


// What's new: every release should have notes in assets/whats_new.json for its versionCode,
// or updaters see nothing new. Warns (doesn't fail) when they're missing.
val whatsNewCode = android.defaultConfig.versionCode ?: 0
val whatsNewFile = file("src/main/assets/whats_new.json")
val checkWhatsNew = tasks.register("checkWhatsNew") {
    inputs.file(whatsNewFile)
    doLast {
        val text = whatsNewFile.readText()
        if (!Regex("\"version\"\\s*:\\s*$whatsNewCode\\b").containsMatchIn(text)) {
            logger.warn("w: What's new has no entry for versionCode $whatsNewCode — add one to app/src/main/assets/whats_new.json")
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkWhatsNew) }
