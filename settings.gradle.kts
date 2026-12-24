pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Moonhome"
include(":app")
// A pretend streaming service, for testing. Never goes on the TV.
include(":demoflix")
project(":demoflix").projectDir = file("preview/demoflix")
