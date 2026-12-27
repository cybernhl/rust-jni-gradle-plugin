package org.kmp.jni.rust.gradle

import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.process.ExecOperations
import org.gradle.process.ExecSpec
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Internal
import java.util.Properties
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

/**
 * Shared cargo invocation support for the JVM/Android tasks.
 * Uses injected [ExecOperations] (no Project capture, no
 * ProcessBuilder) so tasks stay configuration-cache friendly in
 * structure; the tasks themselves are marked
 * notCompatibleWithConfigurationCache for now because cargo/NDK
 * discovery reads environment variables at execution time -- same
 * trade-off as the original inline logic, to revisit once the
 * environment inputs are declared as task inputs.
 */
abstract class CargoSupport : DefaultTask() {

    @get:Inject
    abstract val execOperations: ExecOperations

    /** Marker written by ensureRustToolchain: resolved cargo/rustup
     *  paths and (for provisioned toolchains) RUSTUP_HOME/CARGO_HOME. */
    @get:Internal
    abstract val toolchainMarker: RegularFileProperty

    private fun toolchainProps(): Properties {
        val props = Properties()
        val marker = toolchainMarker.orNull?.asFile
        if (marker != null && marker.isFile) {
            marker.inputStream().use { props.load(it) }
        }
        return props
    }

    protected fun cargoExe(): String =
        toolchainProps().getProperty("cargo") ?: "cargo"

    protected fun rustupExe(): String =
        toolchainProps().getProperty("rustup") ?: "rustup"

    protected fun toolchainEnv(): Map<String, String> {
        val props = toolchainProps()
        val env = mutableMapOf<String, String>()
        props.getProperty("rustupHome")?.takeIf { it.isNotEmpty() }
            ?.let { env["RUSTUP_HOME"] = it }
        props.getProperty("cargoHome")?.takeIf { it.isNotEmpty() }
            ?.let { env["CARGO_HOME"] = it }
        return env
    }

    /** Runs a command, streaming nothing on success and surfacing the
     *  last error-looking lines on failure (CI logs stay readable).
     *  Returns the exit code instead of throwing so callers can
     *  collect per-target failures and report them together. */
    protected fun run(
        command: List<String>,
        environment: Map<String, String>,
        label: String,
    ): Int {
        val output = ByteArrayOutputStream()
        // Explicit Action object: kotlin-dsl's sam-with-receiver
        // compiler plugin breaks plain SAM lambda syntax in plugin
        // modules (learned in HelloWorldJNI 0.0.D-0.0.G).
        val result = execOperations.exec(object : Action<ExecSpec> {
            override fun execute(spec: ExecSpec) {
                spec.setCommandLine(command)
                // ExecSpec.environment replaces, not merges: keep the
                // process environment (PATH, HOME, ...) underneath.
                spec.setEnvironment(System.getenv() + toolchainEnv() + environment)
                spec.setStandardOutput(output)
                spec.setErrorOutput(output)
                spec.setIgnoreExitValue(true)
            }
        })
        val exit = result.exitValue
        if (exit != 0) {
            val text = output.toString(Charsets.UTF_8.name())
            text.lines()
                .filter { line ->
                    val t = line.lowercase()
                    "error" in t || "undefined" in t ||
                        "cannot" in t || "failed" in t
                }
                .takeLast(25)
                .forEach { line ->
                    println(
                        "::error::rustJni $label: " +
                            line.replace(Regex("\u001B\\[[0-9;]*m"), "").take(300)
                    )
                }
        }
        return exit
    }

    protected fun cargoCommand(
        profile: String,
        rustTarget: String,
        manifest: File,
        features: List<String>,
        noDefaultFeatures: Boolean,
        extraArgs: List<String>,
        useZigbuild: Boolean,
    ): List<String> {
        val cmd = mutableListOf(cargoExe())
        if (useZigbuild) cmd += "zigbuild" else cmd += "build"
        when (profile) {
            "release" -> cmd += "--release"
            "dev" -> Unit // cargo default profile
            else -> cmd += listOf("--profile", profile)
        }
        cmd += listOf("--target", rustTarget)
        cmd += listOf("--manifest-path", manifest.absolutePath)
        if (noDefaultFeatures) cmd += "--no-default-features"
        if (features.isNotEmpty()) {
            cmd += listOf("--features", features.joinToString(","))
        }
        cmd += extraArgs
        return cmd
    }

    protected fun requireLibName(libName: String?): String {
        if (libName.isNullOrBlank()) {
            throw GradleException(
                "[org.kmp.jni.rust] rustJni.libName is not set. " +
                    "Set it to the crate's [lib] name, e.g. " +
                    "rustJni { libName.set(\"russh_ffi\") }."
            )
        }
        return libName
    }

    protected fun requireManifest(crateDir: File): File {
        val manifest = File(crateDir, "Cargo.toml")
        if (!manifest.isFile) {
            throw GradleException(
                "[org.kmp.jni.rust] Cargo.toml not found at " +
                    "${manifest.absolutePath}. Set rustJni.crateDir " +
                    "to the directory containing your crate."
            )
        }
        return manifest
    }
}
