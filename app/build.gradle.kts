import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.tracer)
    alias(libs.plugins.roborazzi)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// OAuth web client ID used as serverClientId for Credential Manager (research R12).
// Read from local.properties (google.webClientId) or the GOOGLE_WEB_CLIENT_ID env var in CI.
val webClientId: String = localProperties.getProperty("google.webClientId")
    ?: System.getenv("GOOGLE_WEB_CLIENT_ID")
    ?: ""

// Tracer (apptracer.ru) project tokens, feature 003 research R2: from local.properties
// (tracer.appToken, tracer.pluginToken) or the TRACER_* env vars, which CI sets only for the
// builds that are published. Without the app token Tracer is disabled in the build.
val tracerAppToken: String = localProperties.getProperty("tracer.appToken")
    ?: System.getenv("TRACER_APP_TOKEN")
    ?: ""
val tracerPluginToken: String = localProperties.getProperty("tracer.pluginToken")
    ?: System.getenv("TRACER_PLUGIN_TOKEN")
    ?: ""

// The attached script is uploaded by the app from its assets (research R11).
val scriptAssetsDir = layout.buildDirectory.dir("generated/scriptAssets")
val copyScriptAssets by tasks.registering(Sync::class) {
    from(rootProject.file("apps-script")) {
        include("appsscript.json", "Code.gs", "Logic.gs", "Enable.html")
    }
    into(scriptAssetsDir.map { it.dir("apps-script") })
}

android {
    namespace = "com.workoutrec"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.workoutrec"
        minSdk = 26
        targetSdk = 36
        // CI passes -PversionCode=<run number> so each published APK installs over the previous one.
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        // The build number is the last part, so Tracer and the phone's app info show which release it is.
        versionName = "0.1.$versionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "WEB_CLIENT_ID", "\"$webClientId\"")
        // Feature 003: Tracer only starts in builds that have its token (research R2).
        buildConfigField("boolean", "TRACER_ENABLED", tracerAppToken.isNotBlank().toString())
    }

    signingConfigs {
        // CI signs with a shared debug key when DEBUG_KEYSTORE_FILE is set (from the
        // DEBUG_KEYSTORE_BASE64 secret). A stable key lets published APKs update each other and
        // keeps the SHA-1 registered for the Android OAuth client valid (research R12).
        getByName("debug") {
            System.getenv("DEBUG_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let { path ->
                storeFile = file(path)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        // Google Play upload key, from the UPLOAD_KEYSTORE_BASE64 / UPLOAD_KEYSTORE_PASSWORD
        // secrets in CI. Play re-signs the bundle with its app signing key.
        create("upload") {
            System.getenv("UPLOAD_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let { path ->
                storeFile = file(path)
                storeType = "pkcs12"
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.getByName("upload").takeIf { it.storeFile != null }?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // Tracer puts its build info into generated resources (off by default from AGP 9).
        resValues = true
    }

    sourceSets["main"].assets.srcDir(scriptAssetsDir)
    // Room schemas, for migration tests on the device (research R1).
    sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isReturnDefaultValues = true
        // The screen gallery renders with Robolectric, which needs the app's resources.
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        // FR-014: every user-visible text must come from resources and exist in English and Russian.
        error += setOf("HardcodedText", "MissingTranslation", "ExtraTranslation")
    }
}

tasks.named("preBuild") { dependsOn(copyScriptAssets) }

tracer {
    create("defaultConfig") {
        appToken = tracerAppToken
        pluginToken = tracerPluginToken
        isDisabled = tracerAppToken.isBlank()
        uploadMapping = false
        dontFailOnUploadFailure = true
    }
    // contracts/monitoring.md "Project and environments".
    create("debug") { environment = "github" }
    create("release") {
        environment = "play"
        // Only the optimized Play build needs a mapping for readable reports (FR-004).
        uploadMapping = tracerAppToken.isNotBlank() && tracerPluginToken.isNotBlank()
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.play.services.auth)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.okhttp)
    implementation(platform(libs.tracer.platform))
    implementation(libs.tracer.crash.report)
    implementation(libs.tracer.heap.dumps)
    implementation(libs.tracer.disk.usage)
    implementation(libs.tracer.profiler.sampling)
    implementation(libs.tracer.profiler.systrace)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
