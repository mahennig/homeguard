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
include("plugins:github")
include("plugins:tailscale")
include("plugins:cloudflare")
include("plugins:hibp")
include("plugins:windows-agent")
include("plugins:synology")
include("app")
