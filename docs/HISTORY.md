# History / 開發沿革

每個重要決策追加一筆（日期、決策、理由、驗證證據），只追加不改寫。

## 2026-12-25 委託與研究

- Sit 經 event-doorbell issue #15 委託：參考 HelloWorldJNI
  （`org.kmp.jni` CMake plugin）、mozilla/rust-android-gradle、
  MatrixDev/GradleAndroidRustPlugin 與全網搜尋（含 GitHub/GitLab/
  Bitbucket/Codeberg/Gitee/中國大陸），把 connectcmpbot_rust
  `shared-communication/build.gradle.kts` 約 230 行 inline russh
  native 建置抽成新的 Rust JNI Android/JVM Gradle plugin，先本地嘗試。
- 研究結論見 `docs/research-2026-12-25.md`：現成 plugin
  （rodroidmods、Gobley 等）皆綁 KMP/UniFFI 形狀，未涵蓋
  connectcmpbot 已驗證行為（JVM 五 target jar 資源、zigbuild cross、
  Windows mingw 例外、required 失敗語意、prebuilt 目錄），故自抽。
- 本地 prototype 完成（plugin + desktop/android 範例 + hello crate +
  CI workflow 草稿），盲寫未編譯（Gradle 不在本機跑，走 Actions）。

## 2026-12-26 先維持本地

- Sit 決定先維持本地 prototype、看完報告再決定，不建 repo、不推送。

## 2026-12-27 定版並開 repo

- Sit 開 repo `cybernhl/rust-jni-gradle-plugin` 並加 deploy key。
- 決策（毛毛建議、Sit 開 repo 採行）：plugin id `org.kmp.jni.rust`
  與 `org.kmp.jni` 成對；第一版不用 UniFFI（russh-ffi 手寫 JNI
  已驗證，UniFFI 是綁定產生層、與建置打包不同層，之後可選加
  bindgen task）；iOS staticlib 第一版不進；CI 旗標改名
  `-PrustJni.*` 並保留 `-PrusshNative*` 相容別名（新名優先）。
- 補上 Gradle wrapper（8.13，與 HelloWorldJNI 同版）使 jitpack.yml
  的 `./gradlew` 可用；研究報告一併入 repo。
- 推送後以 GitHub Actions 驗證：plugin publishToMavenLocal、
  desktop 範例三 OS run、Android 範例 assembleDebug 且 APK 含
  arm64-v8a/x86_64 兩份 .so。結果追加於下。

## 2026-12-27 CI 首跑修復（run #1–#6）

- 診斷方式：失敗 job 把 gradle log 根因行輸出成公開 annotation。
- 死因三處，皆盲寫疏漏：(1) KDoc 內 `native/**` 與 `ndk/*` 觸發
  Kotlin 巢狀 block comment，吞掉 Extension 後半；(2) CargoSupport
  未繼承 DefaultTask 且為 internal；(3) android task 的 ndkDir
  同時標 @Internal 與 @Optional，Gradle validation 拒絕。
- run #6（0bd87ae）：plugin publishToMavenLocal、android
  assembleDebug（APK 含兩 ABI .so）、desktop ubuntu/windows 皆綠；
  desktop macos 因 runner 容量排隊中，結果待補。
- macos desktop 排隊後完成，run #6 全綠；打 tag `0.0.A`（0bd87ae）。

## 2026-12-28 0.0.B：FVM 式 toolchain provisioning

- Sit 經 issue #21/#22 問 plugin 能否模仿 FVM 內建取得 Rust，
  避免使用者沒安裝。評估：rustup 本身即版本管理器
  （rust-toolchain.toml per-project pin），缺的是 provisioning；
  不打包 toolchain 進 plugin（幾百 MB、每 OS/arch 一份），
  改宣告版本、自動下載、共用快取。Sit 核准照設計做。
- 實作 `ensureRustToolchain`：解析順序 cargoPath > plugin 快取
  （~/.gradle/rust-jni/toolchains/<version>-<host>）> PATH cargo
  > 官方 rustup-init 下載（SHA-256 驗證、minimal profile、
  不改 PATH、跨專案共用快取、install lock 序列化）。
  模式 auto/always/never，--offline 不下載；旗標
  -PrustJni.toolchain/provision/cargoPath/toolchainCacheDir/
  distServer，舊 -PrusshNative* 不受影響。version 未設時讀
  crate 的 rust-toolchain.toml。
- CI 新增 provision job：provision=always + 全新快取目錄，
  證明無 PATH cargo 也能下載 toolchain 並跑通 desktop 範例。
