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
