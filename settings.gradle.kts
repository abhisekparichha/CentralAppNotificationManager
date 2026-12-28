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

rootProject.name = "CentralAppNotificationManager"

include(":app")
include(":core:model")
include(":core:data")
include(":core:platform")
include(":core:designsystem")
include(":core:testing")
include(":feature:apps")
include(":feature:notifications")
include(":feature:wellbeing")
include(":feature:onboarding")
