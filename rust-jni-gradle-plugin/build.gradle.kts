plugins {
    // Same baseline as HelloWorldJNI's jni-gradle-plugin: kotlin-dsl
    // ties the embedded Kotlin version to the Gradle version
    // (Gradle 8.13 -> Kotlin 2.0.21), keeping the plugin binary
    // compatible across Gradle 8.13 and 9.x without extra downloads.
    `kotlin-dsl`
    `java-gradle-plugin`
    `maven-publish`
}

// JitPack rewrites coordinates to
// com.github.<owner>.<repo>:rust-jni-gradle-plugin:<tag>;
// these values only matter for local publishing.
group = "org.kmp.jni.rust"
version = "0.0.B"

gradlePlugin {
    plugins {
        create("rustJni") {
            id = "org.kmp.jni.rust"
            implementationClass =
                "org.kmp.jni.rust.gradle.RustJniPlugin"
            displayName = "Rust JNI plugin (Android/JVM desktop)"
            description =
                "Builds a Rust JNI cdylib with Cargo for JVM desktop " +
                    "(windows/linux/macos, native or cargo-zigbuild " +
                    "cross, mingw for Windows dlls) and Android " +
                    "(per-ABI via NDK clang), staging JVM natives as " +
                    "jar resources and Android natives as jniLibs."
        }
    }
}

kotlin {
    jvmToolchain(17)
}
