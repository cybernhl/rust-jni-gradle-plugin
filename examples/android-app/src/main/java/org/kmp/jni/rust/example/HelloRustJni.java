package org.kmp.jni.rust.example;

/** Android example: identical class/method to the desktop example,
 *  so the same Rust cdylib symbol works on both. */
public class HelloRustJni {
    static {
        System.loadLibrary("hello_rust_jni");
    }

    public native String greeting();
}
