plugins {
    id("org.kmp.jni.rust")
    id("com.android.application") version "8.11.1"
}

android {
    namespace = "org.kmp.jni.rust.example.android"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "org.kmp.jni.rust.example.android"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.0.A"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main") {
            // Plugin stages <abi>/libhello_rust_jni.so here.
            jniLibs.srcDir(layout.projectDirectory.dir("src/main/jniLibs"))
        }
    }
}

rustJni {
    crateDir.set(layout.projectDirectory.dir("../../rust/hello-rust-jni"))
    libName.set("hello_rust_jni")
    // Android-only example: no JVM desktop targets.
    jvmTargets.set(emptyList())
    androidJniLibsDir.set(layout.projectDirectory.dir("src/main/jniLibs"))
}
