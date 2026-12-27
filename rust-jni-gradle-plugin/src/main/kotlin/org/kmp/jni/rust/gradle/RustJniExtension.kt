package org.kmp.jni.rust.gradle

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property

/**
 * Configuration for the `org.kmp.jni.rust` plugin.
 *
 * Extracted from the inline native-build logic that used to live in
 * connectcmpbot_rust `shared-communication/build.gradle.kts`
 * (buildRusshNativeJvm / buildRusshNativeAndroid), following the same
 * shape as HelloWorldJNI's `org.kmp.jni` CMake plugin: one extension,
 * sensible defaults, Gradle-property overrides for CI, and tasks wired
 * into the consuming build by name so no AGP/KMP type is baked in.
 *
 * ```
 * rustJni {
 *     crateDir.set(layout.projectDirectory.dir("../russh-ffi"))
 *     libName.set("russh_ffi")            // Cargo [lib] name, required
 *     profile.set("release")              // cargo profile
 *     jvmTargets.set(listOf("linux-x86_64", "windows-x86_64", ...))
 *     androidAbis.set(listOf("arm64-v8a", "x86_64"))
 *     androidApiLevel.set(24)
 * }
 * ```
 *
 * Every value can also be set from CI without editing the build script:
 * `-PrustJni.enabled=false`, `-PrustJni.cross=zigbuild`,
 * `-PrustJni.required=windows-x86_64,macos-aarch64`,
 * `-PrustJni.prebuiltDir=<dir>`. An explicit `rustJni { }` value wins
 * over the Gradle property (same rule as org.kmp.jni).
 */
abstract class RustJniExtension {

    /** Master switch. Default: true. `-PrustJni.enabled=false` disables
     *  both native tasks (Kotlin-only build; loading fails loudly at
     *  runtime instead of pretending to work). */
    abstract val enabled: Property<Boolean>

    /** Directory containing the crate's Cargo.toml.
     *  Default: `<project>/rust`. */
    abstract val crateDir: DirectoryProperty

    /** Cargo `[lib] name` (without lib prefix / extension), e.g.
     *  `russh_ffi` -> librussh_ffi.so / russh_ffi.dll. Required: the
     *  plugin fails with an explanatory error when unset, because
     *  guessing from Cargo.toml breaks with workspaces. */
    abstract val libName: Property<String>

    /** Cargo profile: `release` (default), `dev`, or a custom profile
     *  name from Cargo.toml. `dev` maps to cargo's debug output dir. */
    abstract val profile: Property<String>

    /** Extra cargo features (`--features a,b`). Default: none. */
    abstract val features: ListProperty<String>

    /** Pass `--no-default-features`. Default: false. */
    abstract val noDefaultFeatures: Property<Boolean>

    /** Extra arguments appended to every cargo invocation. */
    abstract val cargoArgs: ListProperty<String>

    /** Extra environment variables for every cargo invocation.
     *  Target-specific linker/CC variables are added by the plugin
     *  and win over entries here. */
    abstract val environment: MapProperty<String, String>

    // ---- Toolchain provisioning (FVM-style) --------------------------

    /** Rust toolchain version/channel to provision, e.g. `1.85.0`
     *  or `stable`. Unset: read rust-toolchain.toml in the crate
     *  dir, else `stable`. `-PrustJni.toolchain=1.85.0`. */
    abstract val toolchainVersion: Property<String>

    /** Provisioning mode: `auto` (default; explicit cargoPath,
     *  then plugin cache, then PATH cargo, then download),
     *  `always` (cache or download, ignore PATH), `never`
     *  (no download; fail with manual-install instructions).
     *  `-PrustJni.provision=auto|always|never`. */
    abstract val provision: Property<String>

    /** Explicit cargo executable; wins over cache and PATH.
     *  `-PrustJni.cargoPath=<path>`. */
    abstract val cargoPath: RegularFileProperty

    /** Shared toolchain cache directory. Default:
     *  `<gradle user home>/rust-jni/toolchains`, shared across
     *  projects like FVM's SDK cache.
     *  `-PrustJni.toolchainCacheDir=<dir>`. */
    abstract val toolchainCacheDir: DirectoryProperty

    /** Mirror base URL replacing https://static.rust-lang.org
     *  for rustup downloads. `-PrustJni.distServer=<url>`. */
    abstract val distServer: Property<String>

    /** Run `rustup target add <target>` before building each target.
     *  Default: true (matches the inline logic; CI images rarely
     *  preinstall every cross target). */
    abstract val rustupTargetAdd: Property<Boolean>

    // ---- JVM desktop -------------------------------------------------

    /** JVM desktop targets to build, as `<os>-<arch>` ids:
     *  windows-x86_64, linux-x86_64, linux-aarch64, macos-x86_64,
     *  macos-aarch64. Default: all five; non-required, non-host
     *  targets are only attempted in cross mode (see [crossMode]),
     *  so a plain local build stays fast. */
    abstract val jvmTargets: ListProperty<String>

    /** Directory that receives `native/<os>-<arch>/<lib>` for the JVM
     *  jar resources. Default:
     *  `build/generated/rustJni/jvmResources`. The consumer adds it
     *  to its resources source set (one line), or relies on the
     *  plugin's task-name wiring for ProcessResources/jvmJar. */
    abstract val jvmResourcesDir: DirectoryProperty

    /** Cross-compile mode. `zigbuild` = cargo-zigbuild for
     *  linux/macos targets from any host; windows-x86_64 always uses
     *  the mingw-w64 linker instead (zig cc dlls do not export
     *  #[no_mangle] JNI symbols -- learned in connectcmpbot_rust).
     *  Empty (default) = host/native builds only.
     *  `-PrustJni.cross=zigbuild`. */
    abstract val crossMode: Property<String>

    /** JVM target ids that MUST succeed; a missing one fails the
     *  build (never silently swallowed). Default: host platform only.
     *  `-PrustJni.required=windows-x86_64,macos-aarch64`. */
    abstract val requiredJvmTargets: ListProperty<String>

    /** Copy the `native/` tree under `<dir>` into the JVM resources instead of
     *  running cargo (CI: Linux cross products verified for loading
     *  on Windows/macOS runners). `-PrustJni.prebuiltDir=<dir>`. */
    abstract val prebuiltDir: DirectoryProperty

    // ---- Android -----------------------------------------------------

    /** Android ABIs to build: arm64-v8a, armeabi-v7a, x86_64, x86.
     *  Default: arm64-v8a + x86_64 (connectcmpbot_rust's set). */
    abstract val androidAbis: ListProperty<String>

    /** Android API level for the NDK clang linker triple
     *  (`<arch>-linux-android<api>-clang`). Default: 24. */
    abstract val androidApiLevel: Property<Int>

    /** Directory that receives `<abi>/lib<libName>.so`.
     *  Default: `src/androidMain/jniLibs` (AGP KMP library picks it
     *  into the AAR; gitignore it). Point it under build/ and add a
     *  jniLibs srcDir if you prefer generated files out of src/. */
    abstract val androidJniLibsDir: DirectoryProperty

    /** Android NDK directory. Default: ANDROID_NDK_HOME /
     *  ANDROID_NDK_ROOT env, else newest entry under `$ANDROID_HOME/ndk/`. */
    abstract val ndkDir: DirectoryProperty

    /** Shared cargo target directory. Default:
     *  `build/rustJni-target` (kept out of the crate dir so JVM and
     *  Android builds share incremental state but not the source
     *  tree). */
    abstract val cargoTargetDir: DirectoryProperty
}
