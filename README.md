# org.kmp.jni.rust — Rust JNI Gradle Plugin

把 Rust JNI cdylib 的 Cargo 建置做成 Gradle plugin
（`org.kmp.jni.rust`）：JVM desktop 五 target
（windows/linux/macos × x86_64/aarch64）進 jar 資源
`native/<os>-<arch>/`，Android 逐 ABI 進 jniLibs。
是 HelloWorldJNI `org.kmp.jni`（CMake/C++）的 Rust 對應版，
邏輯抽自 connectcmpbot_rust `shared-communication` 的 inline
native 建置。

> 狀態：0.0.A 已打 tag，CI 全綠（plugin publish、desktop
> ubuntu/windows/macos、Android APK jniLibs）；0.0.B 加入
> FVM 式 toolchain provisioning。沿革見 `docs/HISTORY.md`。

## 使用

```kotlin
plugins {
    id("org.kmp.jni.rust") version "0.0.B"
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

Task：`ensureRustToolchain`、`buildRustJniJvm`、
`buildRustJniAndroid`、`buildRustJni`。

## Toolchain provisioning（FVM 式）

沒裝 Rust 也能建：plugin 宣告版本、自動下載、共用快取，
跟 FVM 管 Flutter SDK 同概念（rustup 本身就是版本管理器，
plugin 補的是「連 rustup 都沒裝」這段）。

解析順序（`provision=auto`，預設）：`cargoPath` 指定 >
plugin 快取（`~/.gradle/rust-jni/toolchains/<version>-<host>`，
跨專案共用）> PATH 上的 cargo > 下載官方 rustup-init
（SHA-256 驗證、minimal profile、不改 PATH、免管理員）。
`provision=always` 忽略 PATH；`provision=never` 或
`--offline` 不下載、報手動安裝方式。版本未設時讀 crate 的
`rust-toolchain.toml`，再未設用 `stable`。

```kotlin
rustJni {
    toolchainVersion.set("1.85.0")  // 可省略
    provision.set("auto")           // auto | always | never
    // cargoPath.set(file("/path/to/cargo"))
    // distServer.set("https://mirror.example.com") // rustup 鏡像
}
```
`*ProcessResources`/`jvmJar`/`run`/`test` 自動 dependsOn JVM
task；`*JniLib*`/`merge*Native*` 自動 dependsOn Android task。
`jvmTargets`/`androidAbis` 設空清單停用該邊。

CI 旗標（不改 build script）：

- `-PrustJni.enabled=false` 停用（只編 Kotlin）
- `-PrustJni.cross=zigbuild` cargo-zigbuild cross 產齊五 target
  （Windows dll 例外走 mingw-w64，zig cc 的 dll 不 export JNI symbol）
- `-PrustJni.required=windows-x86_64,macos-aarch64` 必須成功清單
- `-PrustJni.prebuiltDir=<dir>` 複製 prebuilt 不編譯
- `-PrustJni.toolchain=1.85.0` 指定 toolchain 版本
- `-PrustJni.provision=auto|always|never` provisioning 模式
- `-PrustJni.cargoPath=<path>` 指定 cargo 執行檔
- `-PrustJni.toolchainCacheDir=<dir>` toolchain 快取目錄
- `-PrustJni.distServer=<url>` rustup 下載鏡像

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

研究報告見 `docs/research-2026-12-25.md`，開發沿革見 `docs/HISTORY.md`。
