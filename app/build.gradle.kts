import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}
// Raising this on main publishes a release. Each part stays below 100.
val appVersion = "0.2.3"

// The release key lives outside the project. Without it, release builds come out unsigned.
val signing = Properties().apply {
    val text = providers.fileContents(
        layout.projectDirectory.file(System.getProperty("user.home") + "/.android/apollo-android/signing.properties"),
    ).asText.orNull
    if (text != null) load(text.reader())
}
android {
    namespace = "dev.blahaj.apollo"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "dev.blahaj.apollo"
        minSdk = 31
        targetSdk = 37
        versionCode = appVersion.split(".").fold(0) { code, part -> code * 100 + part.toInt() }
        versionName = appVersion
    }
    if (!signing.isEmpty) {
        signingConfigs.create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        // The same key where there is one, so development builds and releases can replace each other.
        debug { signingConfigs.findByName("release")?.let { signingConfig = it } }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    // Screenshot tests read demo state directly on purpose.
    lint { ignoreTestSources = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "1536m"
                it.maxParallelForks = 2
            }
        }
    }
}
dependencies {
    implementation(project(":apollo-client"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.graphics.shapes)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.nav3.runtime)
    implementation(libs.browser)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.camera.video)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.emoji.picker)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.coroutines.test)
}

// Also check JVM modules before building the app, including release builds.
tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(":apollo-client:checkAndroidCompatibility")
}
