package org.kmp.jni.rust.gradle

import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Builds the Rust cdylib per Android ABI with the NDK clang as
 * linker/CC (no cargo-ndk dependency -- same approach as the inline
 * original) and stages `<abi>/lib<libName>.so` under [outputDir]
 * for AGP to package into the AAR/APK jniLibs.
 */
abstract class BuildRustJniAndroidTask : CargoSupport() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val crateDir: DirectoryProperty

    @get:Input
    abstract val libName: Property<String>

    @get:Input
    abstract val profile: Property<String>

    @get:Input
    abstract val features: ListProperty<String>

    @get:Input
    abstract val noDefaultFeatures: Property<Boolean>

    @get:Input
    abstract val cargoArgs: ListProperty<String>

    @get:Input
    abstract val environment: MapProperty<String, String>

    @get:Input
    abstract val rustupTargetAdd: Property<Boolean>

    @get:Input
    abstract val androidAbis: ListProperty<String>

    @get:Input
    abstract val androidApiLevel: Property<Int>

    @get:Internal
    @get:Optional
    abstract val ndkDir: DirectoryProperty

    @get:Internal
    abstract val cargoTargetDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun build() {
        val lib = requireLibName(libName.orNull)
        val manifest = requireManifest(crateDir.get().asFile)
        val ndk = resolveNdk()
        val toolchain = resolveToolchainBin(ndk)
        val exeExt = if (isWindowsHost()) ".cmd" else ""
        val targetDir = cargoTargetDir.get().asFile
        val api = androidApiLevel.get()
        val outDir = outputDir.get().asFile

        for (abi in androidAbis.get()) {
            val target = RustTargets.androidByAbi(abi)
            if (rustupTargetAdd.get()) {
                run(
                    listOf("rustup", "target", "add", target.rustTarget),
                    emptyMap(), "$abi rustup",
                )
            }
            val linker = File(
                toolchain,
                "${target.clangPrefix}-linux-android$api-clang$exeExt",
            )
            if (!linker.isFile) {
                throw GradleException(
                    "[org.kmp.jni.rust] NDK linker not found: " +
                        "${linker.absolutePath} (apiLevel=$api). " +
                        "Check rustJni.androidApiLevel / ndkDir."
                )
            }
            val envKey = target.rustTarget.uppercase().replace('-', '_')
            val env = environment.get().toMutableMap()
            env["CARGO_TARGET_DIR"] = targetDir.absolutePath
            env["CARGO_TARGET_${envKey}_LINKER"] = linker.absolutePath
            env["CC_${target.rustTarget}"] = linker.absolutePath
            env["AR_${target.rustTarget}"] =
                File(toolchain, "llvm-ar$exeExt").absolutePath
            env["RANLIB_${target.rustTarget}"] =
                File(toolchain, "llvm-ranlib$exeExt").absolutePath
            env["TARGET_CC"] = linker.absolutePath
            env["TARGET_AR"] = File(toolchain, "llvm-ar$exeExt").absolutePath

            val cmd = cargoCommand(
                profile = profile.get(),
                rustTarget = target.rustTarget,
                manifest = manifest,
                features = features.get(),
                noDefaultFeatures = noDefaultFeatures.get(),
                extraArgs = cargoArgs.get(),
                useZigbuild = false,
            )
            val exit = run(cmd, env, abi)
            val src = File(
                targetDir,
                "${target.rustTarget}/" +
                    "${RustTargets.profileDir(profile.get())}/lib$lib.so",
            )
            if (exit != 0 || !src.isFile) {
                throw GradleException(
                    "[org.kmp.jni.rust] Android build failed for $abi " +
                        "(${target.rustTarget} exit=$exit exists=${src.exists()})"
                )
            }
            val dst = File(outDir, "$abi/lib$lib.so")
            dst.parentFile.mkdirs()
            src.copyTo(dst, overwrite = true)
            println("rustJni: built lib$lib.so for $abi")
        }
    }

    private fun resolveNdk(): File {
        if (ndkDir.isPresent) {
            val dir = ndkDir.get().asFile
            if (dir.isDirectory) return dir
            throw GradleException(
                "[org.kmp.jni.rust] rustJni.ndkDir does not exist: " +
                    dir.absolutePath
            )
        }
        for (name in listOf("ANDROID_NDK_HOME", "ANDROID_NDK_ROOT")) {
            val value = System.getenv(name)
            if (!value.isNullOrBlank() && File(value).isDirectory) {
                return File(value)
            }
        }
        val sdk = System.getenv("ANDROID_HOME")
            ?: System.getenv("ANDROID_SDK_ROOT")
        if (!sdk.isNullOrBlank()) {
            val newest = File(sdk, "ndk").listFiles()
                ?.filter { it.isDirectory }
                ?.maxByOrNull { it.name }
            if (newest != null) return newest
        }
        throw GradleException(
            "[org.kmp.jni.rust] Android NDK not found. Set " +
                "rustJni.ndkDir, ANDROID_NDK_HOME, or install an NDK " +
                "under \$ANDROID_HOME/ndk/."
        )
    }

    private fun resolveToolchainBin(ndk: File): File {
        val prebuilt = File(ndk, "toolchains/llvm/prebuilt")
        val hostTag = when {
            isWindowsHost() -> "windows-x86_64"
            System.getProperty("os.name").lowercase().contains("mac") ->
                "darwin-x86_64"
            else -> "linux-x86_64"
        }
        val preferred = File(prebuilt, hostTag)
        val chosen = if (preferred.isDirectory) preferred
        else prebuilt.listFiles()?.firstOrNull { it.isDirectory }
        if (chosen == null) {
            throw GradleException(
                "[org.kmp.jni.rust] NDK LLVM toolchain not found under " +
                    prebuilt.absolutePath
            )
        }
        return File(chosen, "bin")
    }

    private fun isWindowsHost(): Boolean =
        System.getProperty("os.name").lowercase().contains("windows")
}
