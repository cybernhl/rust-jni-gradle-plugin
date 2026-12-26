# org.kmp.jni.rust — Rust JNI Gradle Plugin (prototype)

把 Rust JNI cdylib 的 Cargo 建置做成 Gradle plugin
（`org.kmp.jni.rust`）：JVM desktop 五 target
（windows/linux/macos × x86_64/aarch64）進 jar 資源
`native/<os>-<arch>/`，Android 逐 ABI 進 jniLibs。
是 HelloWorldJNI `org.kmp.jni`（CMake/C++）的 Rust 對應版，
邏輯抽自 connectcmpbot_rust `shared-communication` 的 inline
native 建置。

> 狀態：本地 prototype，**未建 repo、未推送、未驗證編譯**
> （Gradle 驗證走 GitHub Actions，workflow 已備在
> `.github/workflows/build.yml`）。

## 使用

```kotlin
plugins {
    id("org.kmp.jni.rust") version "0.0.A"
}

rustJni {
    crateDir.set(layout.projectDirectory.dir("../russh-ffi"))
    libName.set("russh_ffi")   // Cargo [lib] name，必填
    // 以下都是預設值，可省略：
    // profile.set("release")
    // jvmTargets.set(listOf("windows-x86_64", "linux-x86_64",
    //     "linux-aarch64", "macos-x86_64", "macos-aarch64"))
    // androidAbis.set(listOf("arm64-v8a", "x86_64"))
    // androidApiLevel.set(24)
}
```

Task：`buildRustJniJvm`、`buildRustJniAndroid`、`buildRustJni`。
`*ProcessResources`/`jvmJar`/`run`/`test` 自動 dependsOn JVM
task；`*JniLib*`/`merge*Native*` 自動 dependsOn Android task。
`jvmTargets`/`androidAbis` 設空清單停用該邊。

CI 旗標（不改 build script）：

- `-PrustJni.enabled=false` 停用（只編 Kotlin）
- `-PrustJni.cross=zigbuild` cargo-zigbuild cross 產齊五 target
  （Windows dll 例外走 mingw-w64，zig cc 的 dll 不 export JNI symbol）
- `-PrustJni.required=windows-x86_64,macos-aarch64` 必須成功清單
- `-PrustJni.prebuiltDir=<dir>` 複製 prebuilt 不編譯

舊 connectcmpbot 旗標 `-PrusshNative` / `-PrusshNativeCross` /
`-PrusshNativeRequired` / `-PrusshNativePrebuiltDir` 仍可作相容別名，
新舊同時設定時以 `-PrustJni.*` 為準。

## 結構

```
rust-jni-gradle-plugin/   plugin 本體
examples/desktop/         JVM desktop 範例（:examples:desktop:run）
examples/android-app/     Android 範例（assembleDebug）
rust/hello-rust-jni/      共用範例 cdylib
```

研究報告見 workspace `your_files/rust-jni-gradle-plugin-research-2026-12-25.md`。
