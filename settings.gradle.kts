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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "APOM"

include(":app")

// Core modules
include(":core:model")
include(":core:common")
include(":core:designsystem")
include(":core:database")
include(":core:datastore")
include(":core:local")
include(":core:innertube")
include(":core:lyrics")
include(":core:audio")
include(":core:downloader")
include(":core:player")

// Feature modules
include(":feature:onboarding")
include(":feature:feed")
include(":feature:local")
include(":feature:search")
include(":feature:player")
include(":feature:audiotune")
include(":feature:stats")
include(":feature:settings")
