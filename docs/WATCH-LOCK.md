# Mimo watch controls

The Wear OS app offers **Lock phone** and **Check status**. Open **Watch controls** from the phone app's welcome screen or Details page. This setup is independent of Muse pairing and accessibility access. After nearby enrollment, Wear OS can send commands directly over Bluetooth or relay them over Wi-Fi or LTE when the paired devices are reachable.

## Build and install

Use JDK 21 and Android SDK platform 36. On Windows without the optional native avatar toolchain, run the following from the repository root.

```powershell
.\gradlew.bat :app:assembleDebug :wear:assembleDebug :app:testDebugUnitTest :wear-protocol:test :core:test --no-configuration-cache -x :avatar:buildAndroidPixel -x :avatar:buildHostPixel
```

Install `app/build/outputs/apk/debug/app-debug.apk` on the phone and `wear/build/outputs/apk/debug/wear-debug.apk` on the watch. Use `adb -s <device> install -r <apk>` for each device. Data Layer requires the same application ID and signing certificate across the two APKs. Use both debug APKs from the same build environment. Treat these as development builds.

## Verify on a paired phone and watch

Keep the devices paired and nearby. Open Mimo on both and check that the watch asks for approval before enrollment.

1. On the phone, open **Watch controls** and tap **Enable device lock**. Review and confirm Android's device-admin prompt. Mimo requests the force-lock policy. Have your normal screen credential available for the test.
2. Tap **Find nearby watches** on the phone and approve the Galaxy Watch by name.
3. With the phone unlocked, tap **Check status** on the watch. Expect **Phone unlocked**.
4. Tap **Lock phone** on the watch. Verify the phone enters the lock screen and the watch returns **Phone locked**.
5. Unlock the phone normally and tap **Check status** on the watch. Expect **Phone unlocked**.
6. On the phone, select **Revoke approved watch**. Verify that the watch again asks for approval, including when the watch requests a lock. **Disable device lock** removes the device-admin grant.

For a remote test, keep the phone online and disconnect Bluetooth between the devices. Confirm the watch is online over Wi-Fi or LTE and that remote connection is available. In Mimo, check status before locking and again after locking. On Samsung Galaxy Wearable, the remote connection setting is under **Watch settings → Advanced features**. LTE requires active watch service. If the phone is unreachable, Mimo reports a connection failure and does not queue the lock for later.

Galaxy Wearable showing **Remotely connected** confirms Samsung's companion connection. MIMO's Google Play services Data Layer request must also receive a fresh reply from the phone. The status update remembers the phone node that last gave a verified reply and probes it directly during handover. When no verified node is saved, it can probe a single known phone even when reachable discovery is empty. It never displays a cached lock state. Test over Wi-Fi first to establish the verified node, then repeat with both watch Wi-Fi and Bluetooth off. Record whether MIMO reports a timeout, an unreachable phone or a disabled relay.

## Authorization

Google Play services authenticates Data Layer traffic against the APK's application ID and signing identity. Initial approval takes place nearby. The phone checks the authenticated sender against the explicitly approved node on every request. Approval is revocable on the phone. Lock requests use a 12-second, single-use challenge bound to the approved node. A restart or revocation invalidates outstanding challenges. The watch issues a lock request only from its lock button. The network relay takes one request for status and two for a lock.

The phone calls Android's `DevicePolicyManager.lockNow()` under the force-lock grant. It requires a configured screen credential and verifies the postcondition with `KeyguardManager.isDeviceLocked`. A missing response is reported as unconfirmed or a connection error. **Check status** requests a fresh reading.

References: [Data Layer security and transports](https://developer.android.com/training/wearables/data/overview), [Samsung remote connection](https://www.samsung.com/us/support/answer/ANS10002854/), and [Android device lock API](https://developer.android.com/reference/android/app/admin/DevicePolicyManager#lockNow()).

## Verification record

- Both debug APKs built on Windows with JDK 21 and the optional native avatar excluded. APK inspection confirmed the same application ID and signing certificate on both devices.
- All 241 host tests passed, including tests for unapproved requests, invalid payloads, wrong-node challenges, expiry, replay and revocation.
- Installed and launched on the Galaxy S24 FE (Android 17, One UI 9) and Galaxy Watch 7 (Android 16, API 36). Before approval, the watch displayed the approval requirement.
- The Galaxy S24 FE was unlocked before the user tapped **Lock phone** on the watch. Android's trust service independently reported the owner state changing from `deviceLocked=0` to `deviceLocked=1`. The user observed the phone lock and confirmed the watch displayed **Phone locked**. Wireless ADB was unavailable for direct watch UI readback during the lock test.
- For the network relay update, installed both debug APKs and ran a second test with the Galaxy Watch 7 connected to Wi-Fi and its Bluetooth disabled. **Check status** returned **Phone unlocked**. After the user tapped **Lock phone**, Android independently reported `deviceLocked=1` and the watch displayed **Phone locked**. LTE-only testing remains pending.
- The user reported that LTE-only MIMO status failed on the installed build while Galaxy Wearable showed a remote connection. The follow-up watch APK built and the Wear protocol host tests passed. Carrier-only validation of the new status path remains open.
