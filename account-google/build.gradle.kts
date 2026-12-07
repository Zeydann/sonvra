import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

/**
 * The OAuth client id is a build-time value: Google's custom-scheme redirect
 * embeds it. It is never committed. Supply it as `sonvra.google.clientId` in
 * `local.properties`, as a Gradle property, or as SONVRA_GOOGLE_CLIENT_ID.
 * With no value the build still succeeds and sign-in stays disabled.
 */
fun googleClientId(): String {
    val local = rootProject.file("local.properties")
    val fromFile = if (local.exists()) {
        Properties()
            .apply { local.inputStream().use { load(it) } }
            .getProperty("sonvra.google.clientId")
    } else {
        null
    }
    return (findProperty("sonvra.google.clientId") as String?)
        ?: fromFile
        ?: System.getenv("SONVRA_GOOGLE_CLIENT_ID")
        ?: ""
}

android {
    namespace = "app.sonvra.account.google"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 26
        buildConfigField(
            "String",
            "GOOGLE_OAUTH_CLIENT_ID",
            "\"${googleClientId().trim()}\"",
        )
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    api(project(":core:domain"))
    implementation(project(":core:data"))

    implementation(libs.appauth)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
