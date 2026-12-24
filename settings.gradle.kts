pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        // Xposed API 82（compileOnly，絕不打包進 dex）
        maven { url = uri("https://api.xposed.info/") }
    }
}
rootProject.name = "MaterialIsland"
include(":app")
