pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "homeguard"

include("core")
include("plugins:mail")
include("plugins:website")
include("plugins:fritzbox")
include("app")
