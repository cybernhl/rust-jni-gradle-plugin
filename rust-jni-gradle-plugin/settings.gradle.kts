// Standalone settings so this module can be built/published on its
// own (JitPack: `./gradlew -p rust-jni-gradle-plugin
// publishToMavenLocal`) and consumed by the root build via
// pluginManagement.includeBuild. Mirrors HelloWorldJNI.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "rust-jni-gradle-plugin"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}
