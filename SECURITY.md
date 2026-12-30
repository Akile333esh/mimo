# Mimo security

## Muse device commands

Inbound phone commands pass through the Security Gateway before reaching Android. The gateway validates the tool name and JSON types, bounds the queue and execution time, and checks the live pause, device-lock, and protected-app policies. The existing recent-command history records outcome codes and timing without storing action arguments or screen content.

Taps, swipes, typing, sensitive key commands, and the equivalent steps inside a plan require **Approve once** in Mimo. Open the **Review Muse action** notification to see the command and target, then approve or deny it. Mimo declines when notifications are unavailable. Approvals expire after 25 seconds, are lost on disconnect or Stop, and cannot be reused. Before delivering input, Mimo checks that the original foreground window and observable screen state have returned. It also checks the live policy again when delivering input. Home, Back and opening an unprotected app remain available without a review.

Mimo protects its own screens and Android Settings and permission panels. Owners can add apps in **Details → Blocked apps**. Choose the banking, payment or other apps you wish to protect there. PayPay is also covered by the existing dedicated stop behavior. The Wear companion retains its separate owner-approved device enrollment and force-lock permission.

## Screenshots

**Share screenshots with Muse** in **Details** starts off. Enable it on Android 14 or later during an active Muse connection. The grant stays in memory for that specific connection and is cleared after the connection ends or the owner pauses. Normal screen reads return accessibility text. Muse must separately request an inline JPEG or an upload, or invoke the capture tool.

Mimo captures the active app window and checks for protected apps, secure windows, password fields, sensitive accessibility content, keyboards, lock state, and changes during capture. It checks consent again when handing image data to the transport. Android cannot reliably identify every piece of sensitive information in app pixels. The toggle permits images to reach the connected Muse session. Turning it off prevents further sharing. An upload already sent may remain in the Muse VM.

## Regression checks

The host tests cover input validation, one-time approval, refusal and timeout, changed or locked screens, disconnect, plan steps, protected apps, password redaction, default-off screenshots, and revocation at capture and send. The Android host tests also check that approval notifications omit the action details and that cancelled requests cannot be completed.

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :wear-protocol:test :app:assembleDebug :wear:assembleDebug --offline --no-configuration-cache -x :avatar:buildAndroidPixel -x :avatar:buildHostPixel
```

Run with Java 21 on Windows after resolving the project dependencies. The optional native avatar is excluded in this configuration.

Phase 1 verification passed 254 host tests (187 core, 63 app and 4 Wear protocol), including 13 new security regressions. The phone, watch and Android instrumentation debug APKs built successfully. Instrumentation execution and a live Muse session were outside this run.

References: [Android window screenshots](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,java.util.concurrent.Executor,android.accessibilityservice.AccessibilityService.TakeScreenshotCallback)) and [Android tapjacking mitigations](https://developer.android.com/privacy-and-security/risks/tapjacking).
