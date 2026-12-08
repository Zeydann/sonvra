import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

/**
 * Mirrors the resolution in :account-google so the exported redirect activity
 * gets the same scheme the OAuth request was built with. Kept out of version
 * control; see local.properties.example.
 */
fun googleRedirectScheme(): String {
    val local = rootProject.file("local.properties")
    val fromFile = if (local.exists()) {
        Properties()
            .apply { local.inputStream().use { load(it) } }
            .getProperty("sonvra.google.clientId")
    } else {
        null
    }
    val clientId = ((findProperty("sonvra.google.clientId") as String?)
        ?: fromFile
        ?: System.getenv("SONVRA_GOOGLE_CLIENT_ID")
        ?: "").trim()
    return if (clientId.endsWith(".apps.googleusercontent.com")) {
        "com.googleusercontent.apps." + clientId.removeSuffix(".apps.googleusercontent.com")
    } else {
        "app.sonvra.googleoauth"
    }
}

android {
    namespace = "app.sonvra"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.sonvra"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        manifestPlaceholders["googleOAuthRedirectScheme"] = googleRedirectScheme()
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":account-google"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:domain"))
    implementation(project(":core:playback"))
    implementation(project(":innertube"))
    implementation(project(":lyrics-kugou"))
    implementation(project(":lyrics-lrclib"))
    implementation(project(":source-subsonic"))
    implementation(project(":source-ytmusic"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.coil.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
