pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "callnudge"
include(":app", ":fitbit_air_core")
project(":fitbit_air_core").projectDir = file("vendor/fitbit-air-core")
