pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Robolectric's large binaries (unit tests only: the Android SDK jar and the native graphics runtime) from
        // Google's Maven Central mirror.
        exclusiveContent {
            forRepository { maven("https://maven-central.storage-download.googleapis.com/maven2") }
            filter {
                includeModule("org.robolectric", "android-all-instrumented")
                includeModule("org.robolectric", "nativeruntime-dist-compat")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "SandosRider"
include(":shared")
include(":app")
