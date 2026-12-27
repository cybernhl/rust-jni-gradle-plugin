package org.kmp.jni.rust.gradle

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
 * Builds the Rust cdylib for JVM desktop targets and stages it as
 * `native/<os>-<arch>/<lib>` under [outputDir] (jar resources; the
 * consumer's loader extracts by OS/arch at runtime, as
 * connectcmpbot_rust's RusshNative does).
 *
 * Behaviour preserved from the inline original:
 * - non-required, non-host targets are only attempted in
 *   `zigbuild` cross mode, so local builds stay fast;
 * - windows-x86_64 in cross mode uses the mingw-w64 linker, NOT
 *   cargo-zigbuild (zig cc dlls do not export #[no_mangle] JNI
 *   symbols: library loads, then UnsatisfiedLinkError);
 * - [requiredTargets] missing after the run fails the build;
 * - [prebuiltDir] copies instead of compiling.
 */
abstract class BuildRustJniJvmTask : CargoSupport() {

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
    abstract val jvmTargets: ListProperty<String>

    @get:Input
    @get:Optional
    abstract val crossMode: Property<String>

    @get:Input
    abstract val requiredTargets: ListProperty<String>

    @get:Internal
    abstract val prebuiltDir: DirectoryProperty

    @get:Internal
    abstract val cargoTargetDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun build() {
        val lib = requireLibName(libName.orNull)
        val outNative = File(outputDir.get().asFile, "native")
        outNative.deleteRecursively()
        outNative.mkdirs()

        val required = requiredTargets.get().toSet()

        if (prebuiltDir.isPresent) {
            val prebuiltRoot = prebuiltDir.get().asFile
            val srcNative = File(prebuiltRoot, "native")
                .takeIf { it.isDirectory } ?: prebuiltRoot
            check(srcNative.isDirectory) {
                "[org.kmp.jni.rust] prebuiltDir does not exist: $prebuiltRoot"
            }
            srcNative.copyRecursively(outNative, overwrite = true)
            checkRequired(outNative, required, "prebuilt")
            println(
                "rustJni: copied prebuilt " +
                    outNative.walkTopDown().filter { it.isFile }
                        .map { it.relativeTo(outNative).path }.toList()
            )
            return
        }

        val manifest = requireManifest(crateDir.get().asFile)
        val targetDir = cargoTargetDir.get().asFile
        val cross = crossMode.orNull == "zigbuild"
        val hostId = RustTargets.hostJvmId()
        val failures = mutableListOf<String>()

        for (id in jvmTargets.get()) {
            val target = RustTargets.jvmById(id)
            val isRequired = id in required
            if (!isRequired && !cross && id != hostId) continue

            val rustTarget = if (cross) target.crossRustTarget else target.rustTarget
            val libFile = target.libFile(lib)
            try {
                if (rustupTargetAdd.get()) {
                    run(
                        listOf(rustupExe(), "target", "add", rustTarget),
                        emptyMap(), "$id rustup",
                    )
                }
                val useMingw = cross && id.startsWith("windows")
                val env = environment.get().toMutableMap()
                env["CARGO_TARGET_DIR"] = targetDir.absolutePath
                if (useMingw) {
                    env["CARGO_TARGET_X86_64_PC_WINDOWS_GNU_LINKER"] =
                        "x86_64-w64-mingw32-gcc"
                    env["CC_x86_64_pc_windows_gnu"] = "x86_64-w64-mingw32-gcc"
                    env["AR_x86_64_pc_windows_gnu"] = "x86_64-w64-mingw32-ar"
                    // llvm-mingw unwind runtime must be linked explicitly
                    env["CARGO_TARGET_X86_64_PC_WINDOWS_GNU_RUSTFLAGS"] =
                        "-C link-arg=-Wl,-Bstatic -C link-arg=-lunwind " +
                            "-C link-arg=-Wl,-Bdynamic"
                }
                val cmd = cargoCommand(
                    profile = profile.get(),
                    rustTarget = rustTarget,
                    manifest = manifest,
                    features = features.get(),
                    noDefaultFeatures = noDefaultFeatures.get(),
                    extraArgs = cargoArgs.get(),
                    useZigbuild = cross && !useMingw,
                )
                val exit = run(cmd, env, id)
                val src = File(
                    targetDir,
                    "$rustTarget/${RustTargets.profileDir(profile.get())}/$libFile",
                )
                if (exit == 0 && src.isFile) {
                    val dst = File(outNative, "$id/$libFile")
                    dst.parentFile.mkdirs()
                    src.copyTo(dst, overwrite = true)
                    println("rustJni: built $libFile for $id")
                } else {
                    failures += "$id ($rustTarget exit=$exit exists=${src.exists()})"
                    println("rustJni: FAILED $id target=$rustTarget exit=$exit")
                }
            } catch (e: Exception) {
                failures += "$id ($rustTarget ${e.message})"
                println("rustJni: FAILED $id target=$rustTarget: ${e.message}")
            }
        }

        checkRequired(outNative, required, "built", failures)
    }

    private fun checkRequired(
        outNative: File,
        required: Set<String>,
        how: String,
        failures: List<String> = emptyList(),
    ) {
        val missing = required.filter { id ->
            outNative.resolve(id).listFiles().isNullOrEmpty()
        }
        check(missing.isEmpty()) {
            "[org.kmp.jni.rust] required JVM targets missing ($how): " +
                "$missing; failures=$failures"
        }
    }
}
