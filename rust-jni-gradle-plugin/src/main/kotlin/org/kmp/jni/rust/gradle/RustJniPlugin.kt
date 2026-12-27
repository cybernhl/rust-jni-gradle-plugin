package org.kmp.jni.rust.gradle

import org.gradle.api.Action
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.specs.Spec
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test
import java.io.File

/**
 * `org.kmp.jni.rust` -- builds a Rust JNI cdylib with Cargo for
 * JVM desktop and Android, the Rust counterpart of HelloWorldJNI's
 * `org.kmp.jni` (CMake/C++).
 *
 * Registers:
 * - `buildRustJniJvm` -- five desktop targets into
 *   `native/<os>-<arch>/` jar resources;
 * - `buildRustJniAndroid` -- per-ABI `.so` into jniLibs;
 * - `buildRustJni` -- aggregate.
 *
 * Wiring is by task name only (no AGP/KMP compile dependency, same
 * approach as org.kmp.jni's reflection-based Android support):
 * `*ProcessResources` / `jvmJar` / `run` / `test` depend on the JVM
 * task; `*JniLib*` / `merge*Native*` depend on the Android task.
 * `run`/`test` also get `java.library.path` pointing at the host
 * target's staged directory for plain desktop projects; KMP
 * consumers that load from jar resources can ignore it.
 *
 * A project with only a JVM target never runs the Android task and
 * vice versa: each task is `onlyIf` its target list is non-empty,
 * and consumers can empty a list to opt out entirely.
 */
class RustJniPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val extension = project.extensions.create(
            "rustJni", RustJniExtension::class.java,
        )

        // Gradle-property conventions (CI overrides); explicit
        // rustJni { } values win. Same rule as org.kmp.jni.
        // Legacy connectcmpbot flag names (-PrusshNative*) are
        // accepted as aliases; the -PrustJni.* name wins when both
        // are set.
        fun prop(name: String, legacy: String): String? =
            project.findProperty(name)?.toString()
                ?: project.findProperty(legacy)?.toString()
        extension.enabled.convention(
            prop("rustJni.enabled", "russhNative")
                ?.toBoolean() ?: true
        )
        extension.crateDir.convention(
            project.layout.projectDirectory.dir("rust")
        )
        extension.profile.convention("release")
        extension.features.convention(emptyList())
        extension.noDefaultFeatures.convention(false)
        extension.cargoArgs.convention(emptyList())
        extension.environment.convention(emptyMap())
        extension.rustupTargetAdd.convention(true)
        project.findProperty("rustJni.toolchain")?.toString()
            ?.takeIf { it.isNotBlank() }?.let {
                extension.toolchainVersion.convention(it)
            }
        extension.provision.convention(
            project.findProperty("rustJni.provision")?.toString()
                ?.takeIf { it.isNotBlank() } ?: "auto"
        )
        project.findProperty("rustJni.cargoPath")?.toString()
            ?.takeIf { it.isNotBlank() }?.let { path ->
                val file = project.objects.fileProperty()
                file.set(File(path))
                extension.cargoPath.convention(file)
            }
        val cacheDir = project.objects.directoryProperty()
        cacheDir.set(
            project.findProperty("rustJni.toolchainCacheDir")
                ?.toString()?.takeIf { it.isNotBlank() }
                ?.let { File(it) }
                ?: File(
                    project.gradle.gradleUserHomeDir,
                    "rust-jni/toolchains",
                )
        )
        extension.toolchainCacheDir.convention(cacheDir)
        project.findProperty("rustJni.distServer")?.toString()
            ?.takeIf { it.isNotBlank() }?.let {
                extension.distServer.convention(it)
            }
        extension.jvmTargets.convention(
            RustTargets.jvm.map { it.id }
        )
        extension.jvmResourcesDir.convention(
            project.layout.buildDirectory.dir("generated/rustJni/jvmResources")
        )
        prop("rustJni.cross", "russhNativeCross")
            ?.takeIf { it.isNotBlank() }?.let { cross ->
                extension.crossMode.convention(cross)
            }
        extension.requiredJvmTargets.convention(
            prop("rustJni.required", "russhNativeRequired")
                ?.split(",")?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: listOf(RustTargets.hostJvmId())
        )
        prop("rustJni.prebuiltDir", "russhNativePrebuiltDir")
            ?.takeIf { it.isNotBlank() }?.let { path ->
                val dir = project.objects.directoryProperty()
                dir.set(File(path))
                extension.prebuiltDir.convention(dir)
            }
        extension.androidAbis.convention(listOf("arm64-v8a", "x86_64"))
        extension.androidApiLevel.convention(24)
        extension.androidJniLibsDir.convention(
            project.layout.projectDirectory.dir("src/androidMain/jniLibs")
        )
        extension.cargoTargetDir.convention(
            project.layout.buildDirectory.dir("rustJni-target")
        )

        val enabledSpec = object : Spec<Task> {
            override fun isSatisfiedBy(task: Task): Boolean =
                extension.enabled.get()
        }

        val ensureToolchain = project.tasks.register(
            "ensureRustToolchain",
            EnsureRustToolchainTask::class.java,
            object : Action<EnsureRustToolchainTask> {
                override fun execute(task: EnsureRustToolchainTask) {
                    task.setGroup("build")
                    task.setDescription(
                        "Resolves or downloads the Rust toolchain " +
                            "(FVM-style provisioning)."
                    )
                    task.onlyIf(enabledSpec)
                    task.onlyIf(object : Spec<Task> {
                        override fun isSatisfiedBy(t: Task): Boolean =
                            extension.androidAbis.get().isNotEmpty() ||
                                !extension.prebuiltDir.isPresent
                    })
                    task.notCompatibleWithConfigurationCache(
                        "toolchain discovery reads environment at execution time"
                    )
                    task.crateDir.convention(extension.crateDir)
                    task.toolchainVersion.convention(
                        extension.toolchainVersion
                    )
                    task.provisionMode.convention(extension.provision)
                    task.cargoPath.convention(extension.cargoPath)
                    task.cacheDir.convention(
                        extension.toolchainCacheDir
                    )
                    task.distServer.convention(extension.distServer)
                    task.offline.convention(
                        project.gradle.startParameter.isOffline
                    )
                    task.markerFile.convention(
                        project.layout.buildDirectory.file(
                            "rustJni/toolchain.properties"
                        )
                    )
                }
            },
        )

        val buildJvm = project.tasks.register(
            "buildRustJniJvm",
            BuildRustJniJvmTask::class.java,
            object : Action<BuildRustJniJvmTask> {
                override fun execute(task: BuildRustJniJvmTask) {
                    task.setGroup("build")
                    task.setDescription(
                        "Builds the Rust JNI library for JVM desktop targets."
                    )
                    task.onlyIf(enabledSpec)
                    task.onlyIf(object : Spec<Task> {
                        override fun isSatisfiedBy(t: Task): Boolean =
                            extension.jvmTargets.get().isNotEmpty()
                    })
                    task.notCompatibleWithConfigurationCache(
                        "cargo/NDK discovery reads environment at execution time"
                    )
                    task.crateDir.convention(extension.crateDir)
                    task.libName.convention(extension.libName)
                    task.profile.convention(extension.profile)
                    task.features.convention(extension.features)
                    task.noDefaultFeatures.convention(
                        extension.noDefaultFeatures
                    )
                    task.cargoArgs.convention(extension.cargoArgs)
                    task.environment.convention(extension.environment)
                    task.rustupTargetAdd.convention(
                        extension.rustupTargetAdd
                    )
                    task.jvmTargets.convention(extension.jvmTargets)
                    task.crossMode.convention(extension.crossMode)
                    task.requiredTargets.convention(
                        extension.requiredJvmTargets
                    )
                    task.prebuiltDir.convention(extension.prebuiltDir)
                    task.cargoTargetDir.convention(
                        extension.cargoTargetDir
                    )
                    task.outputDir.convention(extension.jvmResourcesDir)
                    task.toolchainMarker.convention(
                        ensureToolchain.flatMap { it.markerFile }
                    )
                    task.dependsOn(ensureToolchain)
                }
            },
        )

        val buildAndroid = project.tasks.register(
            "buildRustJniAndroid",
            BuildRustJniAndroidTask::class.java,
            object : Action<BuildRustJniAndroidTask> {
                override fun execute(task: BuildRustJniAndroidTask) {
                    task.setGroup("build")
                    task.setDescription(
                        "Builds the Rust JNI library for Android ABIs."
                    )
                    task.onlyIf(enabledSpec)
                    task.onlyIf(object : Spec<Task> {
                        override fun isSatisfiedBy(t: Task): Boolean =
                            extension.androidAbis.get().isNotEmpty()
                    })
                    task.notCompatibleWithConfigurationCache(
                        "cargo/NDK discovery reads environment at execution time"
                    )
                    task.crateDir.convention(extension.crateDir)
                    task.libName.convention(extension.libName)
                    task.profile.convention(extension.profile)
                    task.features.convention(extension.features)
                    task.noDefaultFeatures.convention(
                        extension.noDefaultFeatures
                    )
                    task.cargoArgs.convention(extension.cargoArgs)
                    task.environment.convention(extension.environment)
                    task.rustupTargetAdd.convention(
                        extension.rustupTargetAdd
                    )
                    task.androidAbis.convention(extension.androidAbis)
                    task.androidApiLevel.convention(
                        extension.androidApiLevel
                    )
                    task.ndkDir.convention(extension.ndkDir)
                    task.cargoTargetDir.convention(
                        extension.cargoTargetDir
                    )
                    task.outputDir.convention(
                        extension.androidJniLibsDir
                    )
                    task.toolchainMarker.convention(
                        ensureToolchain.flatMap { it.markerFile }
                    )
                    task.dependsOn(ensureToolchain)
                }
            },
        )

        project.tasks.register(
            "buildRustJni",
            object : Action<Task> {
                override fun execute(task: Task) {
                    task.setGroup("build")
                    task.setDescription(
                        "Builds the Rust JNI library for JVM desktop and Android."
                    )
                    task.dependsOn(buildJvm, buildAndroid)
                }
            },
        )

        // Task-name wiring (matches the inline original's rules).
        project.tasks.configureEach(object : Action<Task> {
            override fun execute(task: Task) {
                val name = task.name
                if (name.contains("ProcessResources") || name == "jvmJar") {
                    task.dependsOn(buildJvm)
                }
                if (name.contains("JniLib", ignoreCase = true) ||
                    (name.startsWith("merge") && name.contains("Native"))
                ) {
                    task.dependsOn(buildAndroid)
                }
            }
        })

        // Plain desktop JVM: run/test load via java.library.path.
        val hostNativeDir = {
            File(
                extension.jvmResourcesDir.get().asFile,
                "native/${RustTargets.hostJvmId()}",
            )
        }
        project.tasks.withType(JavaExec::class.java).configureEach(
            object : Action<JavaExec> {
                override fun execute(task: JavaExec) {
                    if (task.name == "run") {
                        task.dependsOn(buildJvm)
                        task.doFirst(object : Action<Task> {
                            override fun execute(t: Task) {
                                task.systemProperty(
                                    "java.library.path",
                                    hostNativeDir().absolutePath,
                                )
                            }
                        })
                    }
                }
            },
        )
        project.tasks.withType(Test::class.java).configureEach(
            object : Action<Test> {
                override fun execute(task: Test) {
                    // Android unit tests run on the host JVM too, so
                    // they also want the host native library; device
                    // tests (connected*) must not depend on it.
                    if (!task.name.startsWith("connected")) {
                        task.dependsOn(buildJvm)
                        task.doFirst(object : Action<Task> {
                            override fun execute(t: Task) {
                                task.systemProperty(
                                    "java.library.path",
                                    hostNativeDir().absolutePath,
                                )
                            }
                        })
                    }
                }
            },
        )
    }
}
