pluginManagement {
    repositories {
        // repo.maven.apache.org is blocked on some networks; Google's mirror of Maven Central works everywhere.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        google()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        google()
        mavenCentral()
    }
}

rootProject.name = "MedReminder"
include(":app", ":wear", ":wearprotocol")
