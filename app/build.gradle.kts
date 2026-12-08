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

fun resolveAppVersionName(): String {
    val raw = (findProperty("sonvra.versionName") as String?)?.trim().orEmpty()
    require(raw.isNotEmpty()) {
        "Missing sonvra.versionName in gradle.properties."
    }
    return raw
}

fun deriveVersionCode(versionName: String): Int {
    val match = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(versionName)
        ?: throw GradleException(
            "Invalid sonvra.versionName '$versionName': expected major.minor.patch (e.g. 0.1.0).",
        )
    val major = match.groupValues[1].toInt()
    val minor = match.groupValues[2].toInt()
    val patch = match.groupValues[3].toInt()
    if (minor !in 0..99 || patch !in 0..99) {
        throw GradleException(
            "Invalid sonvra.versionName '$versionName': minor and patch must be in 0..99.",
        )
    }
    return major * 10_000 + minor * 100 + patch
}

fun releaseSigningProp(name: String): String? =
    (findProperty(name) as String?)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }

val appVersionName = resolveAppVersionName()
val appVersionCode = deriveVersionCode(appVersionName)

val releaseSigningKeys = listOf(
    "SONVRA_KEYSTORE_PATH",
    "SONVRA_KEYSTORE_PASSWORD",
    "SONVRA_KEY_ALIAS",
    "SONVRA_KEY_PASSWORD",
)
val missingReleaseSigningKeys = releaseSigningKeys.filter { releaseSigningProp(it) == null }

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
        versionCode = appVersionCode
        versionName = appVersionName

        manifestPlaceholders["googleOAuthRedirectScheme"] = googleRedirectScheme()
    }

    signingConfigs {
        if (missingReleaseSigningKeys.isEmpty()) {
            create("release") {
                storeFile = file(releaseSigningProp("SONVRA_KEYSTORE_PATH")!!)
                storePassword = releaseSigningProp("SONVRA_KEYSTORE_PASSWORD")
                keyAlias = releaseSigningProp("SONVRA_KEY_ALIAS")
                keyPassword = releaseSigningProp("SONVRA_KEY_PASSWORD")
            }
        }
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
            signingConfig = signingConfigs.findByName("release")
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

// Fail loudly on release packaging when signing properties are absent instead
// of producing an unsigned APK or silently falling back to the debug key.
tasks.configureEach {
    val isReleasePackageTask = name == "assembleRelease" ||
        name == "packageRelease" ||
        name == "bundleRelease" ||
        name == "validateSigningRelease"
    if (isReleasePackageTask) {
        doFirst {
            if (missingReleaseSigningKeys.isNotEmpty()) {
                throw GradleException(
                    "Release signing is not configured. Missing: " +
                        missingReleaseSigningKeys.joinToString(", ") +
                        ". Set them in ~/.gradle/gradle.properties or environment variables. " +
                        "See docs/release.md.",
                )
            }
            val keystoreFile = file(releaseSigningProp("SONVRA_KEYSTORE_PATH")!!)
            if (!keystoreFile.isFile) {
                throw GradleException(
                    "Release keystore file configured by SONVRA_KEYSTORE_PATH does not exist. " +
                        "See docs/release.md.",
                )
            }
        }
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
