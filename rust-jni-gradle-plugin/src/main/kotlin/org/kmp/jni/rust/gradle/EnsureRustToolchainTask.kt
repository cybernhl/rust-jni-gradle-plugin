package org.kmp.jni.rust.gradle

import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.process.ExecSpec
import java.io.File
import java.io.RandomAccessFile
import java.net.URL
import java.security.MessageDigest
import java.util.Properties
import javax.inject.Inject

/**
 * FVM-style Rust provisioning: declare a version, get a toolchain
 * without having Rust installed first.
 *
 * Resolution order (mode `auto`, the default):
 * explicit cargoPath > plugin cache > cargo on PATH > download.
 * Mode `always` skips PATH (cache or download); mode `never`
 * never downloads and fails with manual-install instructions.
 *
 * Downloads use the official rustup-init from static.rust-lang.org
 * (or [distServer] mirror), verify its SHA-256 against the
 * published checksum file, and install the minimal profile into
 * a cache shared across projects (default under the Gradle user
 * home, like FVM's shared SDK cache). PATH is never modified and
 * no admin rights are needed; build tasks receive RUSTUP_HOME /
 * CARGO_HOME through the marker file this task writes.
 */
abstract class EnsureRustToolchainTask : DefaultTask() {

    @get:Inject
    abstract val execOperations: ExecOperations

    @get:Internal
    abstract val crateDir: DirectoryProperty

    /** Declared toolchain version/channel. Unset: read
     *  rust-toolchain.toml in the crate dir, else `stable`. */
    @get:Input
    @get:Optional
    abstract val toolchainVersion: Property<String>

    /** auto | always | never. */
    @get:Input
    abstract val provisionMode: Property<String>

    @get:Internal
    abstract val cargoPath: RegularFileProperty

    @get:Internal
    abstract val cacheDir: DirectoryProperty

    /** Mirror base URL replacing https://static.rust-lang.org
     *  (also passed to rustup as RUSTUP_DIST_SERVER). */
    @get:Input
    @get:Optional
    abstract val distServer: Property<String>

    @get:Input
    abstract val offline: Property<Boolean>

    @get:OutputFile
    abstract val markerFile: RegularFileProperty

    @TaskAction
    fun ensure() {
        val mode = provisionMode.get().lowercase()
        require(mode in setOf("auto", "always", "never")) {
            "[org.kmp.jni.rust] rustJni.provision must be " +
                "auto, always or never, was: $mode"
        }
        val version = resolveVersion()
        val host = hostTriple()
        val exe = if (host.contains("windows")) ".exe" else ""

        // 1. Explicit cargo wins in every mode.
        if (cargoPath.isPresent) {
            val cargo = cargoPath.get().asFile
            check(cargo.isFile) {
                "[org.kmp.jni.rust] rustJni.cargoPath does not " +
                    "exist: $cargo"
            }
            writeMarker(cargo, sibling(cargo, "rustup$exe"), null, null)
            return
        }

        // 2. Plugin cache.
        val home = File(cacheDir.get().asFile, "$version-$host")
        val cachedCargo = File(home, "cargo/bin/cargo$exe")
        if (cachedCargo.isFile) {
            writeMarker(
                cachedCargo,
                File(home, "cargo/bin/rustup$exe"),
                File(home, "rustup"), File(home, "cargo"),
            )
            return
        }

        // 3. PATH cargo (auto only).
        if (mode == "auto") {
            findOnPath("cargo$exe")?.let { cargo ->
                writeMarker(cargo, findOnPath("rustup$exe"), null, null)
                return
            }
        }

        // 4. Download, unless forbidden/offline.
        if (mode == "never" || offline.get()) {
            throw GradleException(
                "[org.kmp.jni.rust] No Rust toolchain found and " +
                    "provisioning is " +
                    (if (mode == "never") "disabled (provision=never)"
                    else "offline") +
                    ". Install Rust from https://rustup.rs, put " +
                    "cargo on PATH, set rustJni.cargoPath, or use " +
                    "-PrustJni.provision=auto with network access."
            )
        }
        install(home, version, host, exe)
        check(cachedCargo.isFile) {
            "[org.kmp.jni.rust] rustup install finished but " +
                "$cachedCargo is missing"
        }
        writeMarker(
            cachedCargo,
            File(home, "cargo/bin/rustup$exe"),
            File(home, "rustup"), File(home, "cargo"),
        )
    }

    private fun resolveVersion(): String {
        val declared = toolchainVersion.orNull?.takeIf { it.isNotBlank() }
            ?: readToolchainToml()
            ?: "stable"
        require(declared.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*"))) {
            "[org.kmp.jni.rust] Invalid toolchain version: $declared"
        }
        return declared
    }

    private fun readToolchainToml(): String? {
        val dir = crateDir.orNull?.asFile ?: return null
        val toml = File(dir, "rust-toolchain.toml")
            .takeIf { it.isFile } ?: return null
        return Regex("""channel\s*=\s*"([^"]+)"""")
            .find(toml.readText())?.groupValues?.get(1)
    }

    private fun install(home: File, version: String, host: String, exe: String) {
        home.mkdirs()
        // Serialize installs across parallel Gradle builds.
        val lockFile = File(home.parentFile, ".install.lock")
        RandomAccessFile(lockFile, "rw").use { raf ->
            raf.channel.lock().use {
                if (File(home, "cargo/bin/cargo$exe").isFile) return
                doInstall(home, version, host, exe)
            }
        }
    }

    private fun doInstall(home: File, version: String, host: String, exe: String) {
        val base = (distServer.orNull?.takeIf { it.isNotBlank() }
            ?: System.getenv("RUSTUP_DIST_SERVER")
            ?: "https://static.rust-lang.org").trimEnd('/')
        val initName = "rustup-init$exe"
        val url = "$base/rustup/dist/$host/$initName"
        val init = File(home, initName)
        println("rustJni: downloading Rust $version toolchain via $url")
        URL(url).openStream().use { input ->
            init.outputStream().use { input.copyTo(it) }
        }
        verifySha256(init, "$url.sha256")
        init.setExecutable(true)

        val rustupHome = File(home, "rustup")
        val cargoHome = File(home, "cargo")
        val env = mutableMapOf(
            "RUSTUP_HOME" to rustupHome.absolutePath,
            "CARGO_HOME" to cargoHome.absolutePath,
        )
        distServer.orNull?.takeIf { it.isNotBlank() }?.let {
            env["RUSTUP_DIST_SERVER"] = it
        }
        val result = execOperations.exec(object : Action<ExecSpec> {
            override fun execute(spec: ExecSpec) {
                spec.setCommandLine(
                    init.absolutePath, "-y",
                    "--profile", "minimal",
                    "--default-toolchain", version,
                    "--no-modify-path",
                )
                spec.setEnvironment(System.getenv() + env)
                spec.setIgnoreExitValue(true)
            }
        })
        if (result.exitValue != 0) {
            throw GradleException(
                "[org.kmp.jni.rust] rustup-init failed with exit " +
                    "${result.exitValue} installing Rust $version " +
                    "into $home"
            )
        }
        init.delete()
    }

    private fun verifySha256(file: File, checksumUrl: String) {
        val expected = URL(checksumUrl).readText()
            .trim().split(Regex("\\s+")).first().lowercase()
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest()
            .joinToString("") { "%02x".format(it) }
        check(actual == expected) {
            "[org.kmp.jni.rust] SHA-256 mismatch for ${file.name}: " +
                "expected $expected, got $actual"
        }
    }

    private fun writeMarker(
        cargo: File,
        rustup: File?,
        rustupHome: File?,
        cargoHome: File?,
    ) {
        val marker = markerFile.get().asFile
        marker.parentFile.mkdirs()
        val props = Properties()
        props.setProperty("cargo", cargo.absolutePath)
        props.setProperty("rustup", rustup?.absolutePath ?: "rustup")
        props.setProperty("rustupHome", rustupHome?.absolutePath ?: "")
        props.setProperty("cargoHome", cargoHome?.absolutePath ?: "")
        marker.outputStream().use { props.store(it, "rustJni toolchain") }
        println("rustJni: using cargo at ${cargo.absolutePath}")
    }

    private fun sibling(cargo: File, name: String): File? =
        File(cargo.parentFile, name).takeIf { it.isFile }

    private fun findOnPath(name: String): File? =
        System.getenv("PATH")?.split(File.pathSeparator)
            ?.map { File(it, name) }
            ?.firstOrNull { it.isFile && it.canExecute() }

    private fun hostTriple(): String {
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase()
        val arm = arch.contains("aarch64") || arch.contains("arm64")
        return when {
            os.contains("win") -> "x86_64-pc-windows-msvc"
            os.contains("mac") ->
                if (arm) "aarch64-apple-darwin" else "x86_64-apple-darwin"
            arm -> "aarch64-unknown-linux-gnu"
            else -> "x86_64-unknown-linux-gnu"
        }
    }
}
