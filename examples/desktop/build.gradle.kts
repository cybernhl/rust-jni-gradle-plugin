plugins {
    application
    id("org.kmp.jni.rust")
}

application {
    mainClass.set("org.kmp.jni.rust.example.HelloRustJni")
}

rustJni {
    crateDir.set(layout.projectDirectory.dir("../../rust/hello-rust-jni"))
    libName.set("hello_rust_jni")
    // Desktop-only example: no Android ABIs.
    androidAbis.set(emptyList())
}
