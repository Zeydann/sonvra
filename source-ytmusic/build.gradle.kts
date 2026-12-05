plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.sonvra.source.ytmusic"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    api(project(":core:domain"))
    implementation(project(":core:data"))

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    // Pinned on purpose: this extractor scrapes a service that changes often.
    // The whole source is opt-in and can be switched off in Settings.
    implementation(libs.newpipe.extractor) {
        // The javax.script engine is unused on Android and would pull in APIs
        // the platform does not ship.
        exclude(group = "org.mozilla", module = "rhino-engine")
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
