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
    }
}

rootProject.name = "Sonvra"

include(":app")
include(":core:data")
include(":core:designsystem")
include(":core:domain")
include(":core:playback")
include(":lyrics-lrclib")
include(":source-subsonic")
