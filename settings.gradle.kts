rootProject.name = "lapidary"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

// engine: rules, computer players, sessions and networking, shared by the other two
// app:    the JavaFX desktop game
// server: the Spring Boot server for playing online
include("engine", "assistant", "app", "server")
