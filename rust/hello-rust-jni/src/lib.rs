//! Minimal JNI cdylib shared by the desktop and Android examples.
//! The exported symbol name must match the Java class:
//! org.kmp.jni.rust.example.HelloRustJni#greeting (desktop) -- the
//! Android example reuses the same class name in its own package
//! layout via a same-named class, see examples/android-app.

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_org_kmp_jni_rust_example_HelloRustJni_greeting(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let output: JString = env
        .new_string("Hello from Rust JNI!")
        .expect("new_string failed");
    output.into_raw()
}
