pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/google") {
            content { includeGroupByRegex("com\\.android.*|androidx.*|com\\.google.*") }
        }
        google {
            content { includeGroupByRegex("com\\.android.*|androidx.*|com\\.google.*") }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/google") {
            content {
                includeGroupByRegex("com\\.android.*|androidx.*|com\\.google.*")
            }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*|androidx.*|com\\.google.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "iOS-Signal"
include(":app")
