import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Google Maps key: read from the (gitignored) root local.properties or the environment.
// Never commit a key; when blank the app falls back to the keyless OpenStreetMap renderer.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun secretValue(vararg names: String): String = names.firstNotNullOfOrNull { name ->
    (localProps.getProperty(name) ?: System.getenv(name))?.trim()?.takeIf { it.isNotEmpty() }
} ?: ""
val googleMapsApiKey: String = secretValue("GOOGLE_MAPS_API_KEY", "MAPS_API_KEY")
    .replace("\"", "")
    .replace("\\", "")

val releaseApiUrl: String = (project.findProperty("sandos.releaseApiUrl") as String?)
    ?: "https://sandos-backend.onrender.com"

val robolectricSdk: Configuration by configurations.creating {
    isTransitive = false
}

android {
    namespace = "com.sandos.rider"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sandos.rider"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "2.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        buildConfigField("String", "DEFAULT_API_URL", "\"http://192.168.1.6:8000\"")
        buildConfigField("String", "SANDOS_UPI_VPA", "\"sandos.thoraipakkam@okicici\"")
        buildConfigField("String", "SANDOS_UPI_NAME", "\"Sandos Thoraipakkam\"")
        buildConfigField("String", "GOOGLE_MAPS_API_KEY", "\"$googleMapsApiKey\"")
        manifestPlaceholders["GOOGLE_MAPS_API_KEY"] = googleMapsApiKey
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField("String", "DEFAULT_API_URL", "\"http://192.168.1.6:8000\"")
        }
        release {
            // No upload key yet: signed with the debug key so the APK installs on test phones.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            buildConfigField("String", "DEFAULT_API_URL", "\"$releaseApiUrl\"")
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
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.systemProperty("robolectric.logging.enabled", "false")
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            // The Android SDK jar comes through Gradle (cached, proxy-aware); Robolectric itself stays offline.
            val sdkJars = robolectricSdk
            val sdkDir = layout.buildDirectory.dir("robolectric-sdk").get().asFile
            it.inputs.files(sdkJars)
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", sdkDir.absolutePath)
            it.doFirst {
                sdkDir.mkdirs()
                sdkJars.files.forEach { jar -> jar.copyTo(sdkDir.resolve(jar.name), overwrite = true) }
            }
        }
    }
}

dependencies {
    robolectricSdk(libs.robolectric.android.all)
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.play.services.location)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Layout tests measure real text, so Robolectric runs with its native graphics runtime.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.espresso.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.foundation)
    testImplementation(libs.androidx.compose.material3)
    testImplementation(libs.ktor.client.mock)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.junit)
}
