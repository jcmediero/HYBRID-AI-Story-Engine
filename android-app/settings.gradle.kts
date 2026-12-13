pluginManagement {
    repositories {
        google()
        // Alternate Maven Central mirror to avoid transient 404/rate-limit failures in CI.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Alternate Maven Central mirror for Android/Kotlin transitive dependencies.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
    }
}
rootProject.name = "HybridAIStoryEngine"
include(":app")
