import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The permanent signing key stays outside the project.
val keyFolder = File(providers.gradleProperty("wubzKeyDir").orNull ?: System.getenv("WUBZ_KEY_DIR") ?: "no-key")
val key = File(keyFolder, "key.properties").takeIf { it.exists() }?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "app.wubz.player"
    compileSdkVersion("android-37.0")
    defaultConfig {
        applicationId = "app.wubz.player"
        minSdk = 26
        targetSdk = 36
        versionCode = 15
        versionName = "0.6.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Where updates come from. The update check builds an old version that asks the test computer instead.
        val old = project.hasProperty("oldVersion")
        if (old) { versionCode = 1; versionName = "0.0.1" }
        buildConfigField("String", "UPDATES", if (old) "\"http://10.0.2.2:8000\"" else "\"https://wubz.anushrut.com.np\"")
        manifestPlaceholders["cleartext"] = "$old"
    }
    compileOptions {
        // NewPipeExtractor uses Java APIs that older Android versions lack.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources {
        // The app is in English; without this it carries the libraries' labels in 80 more languages.
        localeFilters += "en"
        // The scripts leave half-made song lists beside the real ones. The rest is Android's own list.
        ignoreAssetsPattern = "!*.partial:!.svn:!.git:!.ds_store:!*.scc:.*:<dir>_*:!CVS:!thumbs.db:!picasa.ini:!*~"
    }
    packaging {
        // Descriptions for building against libraries; the app never reads them.
        resources.excludes += listOf("**/*.proto", "META-INF/*.version", "META-INF/**/*.kotlin_module", "kotlin/**", "DebugProbesKt.bin")
    }
    signingConfigs {
        if (key != null) create("permanent") {
            storeFile = File(keyFolder, key.getProperty("storeFile"))
            storePassword = key.getProperty("password")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("password")
        }
    }
    buildTypes {
        release {
            // Leaves out all code and pictures that nothing uses. What is found by name is kept in keep.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "keep.pro")
            // Updates need the same key every time. Without it, this is a test build: don't publish it.
            signingConfig = signingConfigs.getByName(if (key != null) "permanent" else "debug")
        }
    }
    // The song list is shared with the website.
    sourceSets["main"].assets.srcDir("../../app/data")
    sourceSets["androidTest"].assets.srcDir("../../public") // the data that karaoke fetches
    testOptions.unitTests {
        isIncludeAndroidResources = true // screens are opened in tests
        all { it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") }
    }
    lint {
        // AGP 8.10 lint can't follow classes compiled by Kotlin 2.4 and flags every Activity.
        disable += "Instantiatable"
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2026.03.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.media3:media3-exoplayer:1.11.0")
    implementation("androidx.media3:media3-session:1.11.0")
    implementation("androidx.media3:media3-inspector:1.11.0") // reads songs ahead of the player, for karaoke
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("dev.chrisbanes.haze:haze:1.7.1") // frosted glass
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    constraints { implementation("com.google.guava:guava:33.7.2-android") } // Media3 asks for one with a known problem
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(platform("androidx.compose:compose-bom:2026.03.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
