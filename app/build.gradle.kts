import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.isFile) {
        localPropertiesFile.inputStream().use { load(it) }
    }
}
val defaultEndpointOrigin = localProperties
    .getProperty("hermes.default.origin")
    .orEmpty()
val escapedDefaultEndpointOrigin = defaultEndpointOrigin
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
val googleServicesFile = rootProject.file("app/google-services.json")
val hasGoogleServicesJson = googleServicesFile.isFile
if (hasGoogleServicesJson) {
    apply(plugin = "com.google.gms.google-services")
}
val firebaseProperties = mapOf(
    "google_app_id" to localProperties.getProperty("hermes.firebase.app_id").orEmpty(),
    "gcm_defaultSenderId" to localProperties.getProperty("hermes.firebase.sender_id").orEmpty(),
    "google_api_key" to localProperties.getProperty("hermes.firebase.api_key").orEmpty(),
    "project_id" to localProperties.getProperty("hermes.firebase.project_id").orEmpty(),
)
fun escapedResourceValue(value: String): String = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.hermes.dashboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hermes.dashboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField(
            "String",
            "DEFAULT_ENDPOINT_ORIGIN",
            "\"$escapedDefaultEndpointOrigin\"",
        )
        buildConfigField(
            "Boolean",
            "FIREBASE_CONFIGURED",
            (hasGoogleServicesJson || firebaseProperties.values.all(String::isNotEmpty)).toString(),
        )
        if (!hasGoogleServicesJson) {
            firebaseProperties
                .filterValues(String::isNotEmpty)
                .forEach { (name, value) ->
                    resValue("string", name, escapedResourceValue(value))
                }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        buildConfig = true
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.firebase.messaging)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
