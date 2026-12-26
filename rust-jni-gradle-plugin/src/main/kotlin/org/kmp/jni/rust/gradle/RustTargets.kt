package org.kmp.jni.rust.gradle

/** One JVM desktop target: jar sub-directory, cargo target triple
 *  (native and zigbuild-cross spellings differ for Windows), and the
 *  library file name pattern. */
internal data class JvmTarget(
    val id: String,               // e.g. "windows-x86_64"
    val rustTarget: String,       // native build triple
    val crossRustTarget: String,  // zigbuild-mode triple
    val libFile: (String) -> String,
)

internal data class AndroidTarget(
    val abi: String,              // e.g. "arm64-v8a"
    val rustTarget: String,       // e.g. "aarch64-linux-android"
    val clangPrefix: String,      // e.g. "aarch64"
)

internal object RustTargets {

    val jvm: List<JvmTarget> = listOf(
        JvmTarget(
            "windows-x86_64",
            "x86_64-pc-windows-msvc",
            "x86_64-pc-windows-gnu",
        ) { lib -> "$lib.dll" },
        JvmTarget(
            "linux-x86_64",
            "x86_64-unknown-linux-gnu",
            "x86_64-unknown-linux-gnu",
        ) { lib -> "lib$lib.so" },
        JvmTarget(
            "linux-aarch64",
            "aarch64-unknown-linux-gnu",
            "aarch64-unknown-linux-gnu",
        ) { lib -> "lib$lib.so" },
        JvmTarget(
            "macos-x86_64",
            "x86_64-apple-darwin",
            "x86_64-apple-darwin",
        ) { lib -> "lib$lib.dylib" },
        JvmTarget(
            "macos-aarch64",
            "aarch64-apple-darwin",
            "aarch64-apple-darwin",
        ) { lib -> "lib$lib.dylib" },
    )

    val android: List<AndroidTarget> = listOf(
        AndroidTarget("arm64-v8a", "aarch64-linux-android", "aarch64"),
        AndroidTarget("armeabi-v7a", "armv7-linux-androideabi", "armv7a"),
        AndroidTarget("x86_64", "x86_64-linux-android", "x86_64"),
        AndroidTarget("x86", "i686-linux-android", "i686"),
    )

    fun jvmById(id: String): JvmTarget =
        jvm.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException(
                "[org.kmp.jni.rust] Unknown jvmTarget '$id'. " +
                    "Valid: ${jvm.joinToString(", ") { it.id }}"
            )

    fun androidByAbi(abi: String): AndroidTarget =
        android.firstOrNull { it.abi == abi }
            ?: throw IllegalArgumentException(
                "[org.kmp.jni.rust] Unknown androidAbi '$abi'. " +
                    "Valid: ${android.joinToString(", ") { it.abi }}"
            )

    /** Host platform id in the same spelling as [JvmTarget.id]. */
    fun hostJvmId(): String {
        val os = System.getProperty("os.name").lowercase()
        val archRaw = System.getProperty("os.arch").lowercase()
        val arch = if (archRaw == "aarch64" || archRaw == "arm64") "aarch64" else "x86_64"
        return when {
            os.contains("windows") -> "windows-$arch"
            os.contains("mac") -> "macos-$arch"
            else -> "linux-$arch"
        }
    }

    /** Cargo output sub-directory for a profile name. */
    fun profileDir(profile: String): String =
        if (profile == "dev") "debug" else profile
}
