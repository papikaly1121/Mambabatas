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

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
  }
}

rootProject.name = "TRP Shield"

include(":app")

// Include Arne Schwabe's ics-openvpn module once fetched by build_native_libs.sh
if (file("ics-openvpn/main").exists()) {
  include(":ics-openvpn")
  project(":ics-openvpn").projectDir = file("ics-openvpn/main")
}
