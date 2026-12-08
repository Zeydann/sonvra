pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.TeamNewPipe")
            }
        }
    }
}

rootProject.name = "Sonvra"

include(":account-google")
include(":app")
include(":core:data")
include(":core:designsystem")
include(":core:domain")
include(":core:playback")
include(":innertube")
include(":lyrics-kugou")
include(":lyrics-lrclib")
include(":source-subsonic")
include(":source-ytmusic")
