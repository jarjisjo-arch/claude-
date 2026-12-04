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
        // Screenshot runs only (-Pscreenshots=true): Maven Central's original address, used first
        // because repo.maven.apache.org sometimes rate-limits large downloads.
        if (providers.gradleProperty("screenshots").orNull == "true") {
            maven("https://repo1.maven.org/maven2")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "Hourglass"
include(":app")
