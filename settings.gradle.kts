// Prototype root: examples consume the plugin from the included
// build (no publishing needed for local verification in CI).
// Once a repo exists and a tag is pushed, switch to the JitPack
// resolutionStrategy used by HelloWorldJNI (see README).
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    includeBuild("rust-jni-gradle-plugin")
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "rust-jni-gradle-plugin-prototype"

include(":examples:desktop")
include(":examples:android-app")
