package org.kmp.jni.rust.example;

/** Desktop JVM example: same native method as the Android example,
 *  library staged by buildRustJniJvm and found via java.library.path
 *  (wired by the plugin for the run task). */
public class HelloRustJni {
    static {
        System.loadLibrary("hello_rust_jni");
    }

    public native String greeting();

    public static void main(String[] args) {
        System.out.println(new HelloRustJni().greeting());
    }
}
