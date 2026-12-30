# Mimo Phase 0

- [x] Created and verified the public fork at https://github.com/Akile333esh/mimo.
- [x] Cloned both upstreams. MuseDive Android v0.1.3 is commit `0148a2c1783474a28dbc75f65b382bcf4a20e1d9`. WearMouse master is `bc373a8aa258c6892dda46d3c90bf8355d591286`, ahead of release v1.24 (`22913cd`).
- [x] Verified Apache 2.0 license files in both checkouts. Preserve upstream copyright, LICENSE and notices and document modifications when distributing.
- [x] Confirmed Java 17 and Android SDK platform 36 are present. MuseDive compiles and targets API 36, with min SDK 26. WearMouse uses API 34 for min, target and compile.
- [x] Verified the connected Galaxy S24 FE (SM-S721B) reports Android 17, API 37 and One UI 9.
- [x] Verified the Mimo launcher label with aapt, validated the debug APK signature and installed the build through ADB. The app cold-started successfully on the Galaxy S24 FE.
- [x] Verified watch approval, phone locking, and lock-status reporting on the Galaxy Watch 7 and Galaxy S24 FE. See the [watch verification record](WATCH-LOCK.md#verification-record).

## Architecture

MuseDive's Kotlin `:app` module hosts Compose, Android accessibility, voice and pairing. The JVM `:core` module handles Muse transport and commands with a fake Muse test fixture. The `:avatar` module contains the avatar. Reuse these boundaries initially. Place provider-originated actions behind a common policy and approval boundary before they reach the device. Keep inbound Muse commands distinct from request-response provider adapters. WearMouse's Java Bluetooth HID classes are the reference for user-controlled pointer input.

The first watch command should be a deliberate user request to lock the phone. Evaluate a companion message channel and an Android-supported lock API, then test authorization, duplicate commands, timeouts and the reported lock state. Keep the device's native unlock flow.

## Upstream security and release checks

- In v0.1.2 and v0.1.3, pairing storage uses Android Keystore, the screen tree checks password nodes, and the dedicated payment stop matches PayPay. That stop coexists with owner-configurable blocked-app checks.
- In both tags, the screen command includes a JPEG and requests upload unless the corresponding flags explicitly disable those paths. Password-node filtering applies to the tree. It does not sanitize pixels.
- Both downloaded APK SHA-256 hashes matched GitHub asset metadata. Android SDK apksigner verified both and reported the same signing certificate SHA-256: eea5bce8b858a3255bbd96d7911db6307108fd26ec834d9c048ad7bd61805046. Source-to-APK reproducibility and the cause of the Play Protect warning remain unverified.
- Upstream MuseDive issues #26 and #30 cover Play Protect and Windows BLE pairing. WearMouse issues #32 and #35 report connectivity problems on other watch models. Galaxy Watch 7 behavior remains a physical test item.

## Google Play scope

Google Play prohibits autonomous planning and execution through AccessibilityService for a general assistant. Scope the Play candidate around explicit controls, Android-supported APIs and narrow, human-defined deterministic routines if AccessibilityService is needed and declared. See https://support.google.com/googleplay/android-developer/answer/10964491.

Commit 31574a4 sets Mimo as the Gradle project and Android launcher name in both default and Japanese resources. The final Play application ID remains open pending ownership and uniqueness checks.

## Windows build log

The unmodified default build failed at `:avatar:fetchPixel`: Windows resolved `bash` to WSL and WSL has no Linux distribution installed. The first offline test attempt also lacked the OkHttp JVM and MockWebServer artifacts. The native avatar is optional upstream. The retry uses network dependency resolution with those avatar build tasks excluded.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.8.9-hotspot'
Set-Location work/mimo
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :core:test --no-configuration-cache --console=plain -x :avatar:buildAndroidPixel -x :avatar:buildHostPixel
```

Development branch: https://github.com/Akile333esh/mimo/tree/mimo/development

- The unmodified v0.1.3 debug APK assembled successfully with Java 17 and the optional native avatar excluded.
- Java 17 ran 176 core tests. Two PlanTextTest cases failed with LABEL_LENGTH while handling Japanese graphemes. Java 21 passed all 176 core tests and all 59 Android app unit tests.
- The Mimo debug build and the test suites were verified in separate runs after an overlapping Gradle build caused a Windows dex directory lock.
