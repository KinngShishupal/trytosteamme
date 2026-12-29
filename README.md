# tryToStealMe

A **visible, on-device** intruder catcher for Android, built with bare React Native
0.74.5 (Kotlin native side). After a configurable number of **failed unlock attempts**,
it runs **one capture cycle** — a front-camera photo plus a single GPS fix — shows a
**visible notification** while it does so, saves the result on the phone, and (optionally)
backs it up to **your own Google Drive**.

It is meant for protecting a phone **you own**.

## What it does / what it deliberately does NOT do

**Does**

- Registers as a **Device Admin** (only the `watch-login` policy) to learn about failed unlocks.
- Counts consecutive failures; at your threshold, starts a **foreground service**.
- Takes a **front-camera still** (Camera2 + ImageReader, no preview surface).
- Gets **one fused-location fix** and builds a Google Maps link.
- Saves a `photo.jpg` + `meta.json` to a local incident folder you review in-app.
- **Optionally** backs each incident up to **your own Google Drive** (off until you connect it).
- Resets the fail counter on a **correct unlock** and after **reboot** (`BOOT_COMPLETED`).

**Does not (by design)**

- No audio recording.
- No hidden exfiltration. The only off-device copy is a backup to **your own Google Drive**,
  which you turn on by signing into your account inside the app. There is no webhook, no
  third-party server, and no other destination — uploads go only to the signed-in account.
- No silent/stealth operation — every capture is announced by a high-importance notification,
  and the app is a normal, visible app with a launcher icon and a Device Admin entry you can see.

These choices are what keep this an anti-theft tool rather than covert monitoring software.
If you need remote locate/lock/wipe, use Android's built-in **Find Hub**, which is better
suited to that than a custom app.

## Requirements

- Node 18+ and the React Native 0.74 toolchain (JDK 17, Android SDK, platform-tools).
- A **physical Android device** — Device Admin failed-unlock callbacks and the camera don't
  work meaningfully on an emulator. Android 10+ recommended.

## Install & run

```bash
cd D:\REACT_NATIVE_PROJECTS\tryToStealMe
npm install
npx react-native run-android          # with a device connected and USB debugging on
```

For a release APK:

```bash
cd android
./gradlew assembleRelease              # gradlew.bat on Windows
# output: android/app/build/outputs/apk/release/app-release.apk
```

The generated project ships a debug keystore. Set up your own signing config in
`android/app/build.gradle` before distributing a release build.

## First-run setup (in the app)

1. **Grant** camera, location, and notification permissions. For location, choose
   **"Allow all the time"** so a fix can be taken after a failed unlock while the screen is off.
2. **Enable Device Admin** — approve the system dialog.
3. **Ignore battery optimization** — approve so Android is less likely to kill the service.
4. Set the **failed-attempts threshold** and leave the app **Armed**.

## Testing on your device

- Easiest: tap **"Run a test capture."** It performs a full cycle immediately (visible
  notification, photo, location) and the incident appears in the list.
- Realistic: set the threshold (e.g. 3), lock the phone, and enter the wrong PIN/pattern
  that many times. The capture fires on the Nth failure.

Captured incidents are listed in the app with the photo thumbnail, timestamp, reason, and a
Maps link. They are stored in the app's **private internal storage**
(`filesDir/incidents/<id>/`) and are not visible to other apps or the gallery.

## Google Drive backup (optional, one-time setup)

Backup is **off** until you tap **Connect** on the Drive card and sign into your Google
account. Uploads then go to a `tryToStealMe` folder in **that** account's Drive and nowhere
else. For Google Sign-In to work, the build must be registered with a Google OAuth client:

1. Go to the [Google Cloud Console](https://console.cloud.google.com/) and create a project.
2. **APIs & Services → Library →** enable the **Google Drive API**.
3. **OAuth consent screen:** choose **External**, fill in the basics, and under **Test users**
   add your own Google account. (The app uses the `drive.file` scope, which only lets it see
   files it created — it cannot read the rest of your Drive. While the app stays in "testing",
   only the test users you add can sign in, which is fine for personal use.)
4. **Credentials → Create credentials → OAuth client ID → Android.**
   - Package name: `com.trytostealme`
   - SHA-1: get it with `cd android && ./gradlew signingReport` (use the **debug** variant's
     SHA-1 for `run-android`; add a second Android client with your **release** keystore's
     SHA-1 before shipping a release build).

No `google-services.json` or client-id constant is needed: Google matches the sign-in request
by package name + SHA-1 against the Android OAuth client in your project.

## Project layout

```
App.tsx                         # UI: setup checklist, threshold, incident review
src/native/Security.ts          # typed wrapper + runtime-permission helpers
android/app/src/main/java/com/trytostealme/
  AdminReceiver.kt              # DeviceAdminReceiver.onPasswordFailed() -> counts, triggers
  BootReceiver.kt               # BOOT_COMPLETED -> reset counter
  CaptureService.kt             # foreground service, visible notification, one cycle
  CameraCapture.kt              # Camera2 front still, no preview
  LocationHelper.kt             # fused one-shot fix + Maps link
  DriveUploader.kt              # optional upload to the user's own Google Drive (REST)
  IncidentStore.kt              # local incident folders + meta.json
  Prefs.kt                      # threshold / counter / armed (SharedPreferences)
  SecurityModule.kt             # React Native bridge
  SecurityPackage.kt            # ReactPackage registration
android/app/src/main/res/xml/device_admin.xml   # <watch-login> policy
```

## Honest limitations

- **Android 12+ background foreground-service start.** Starting a foreground service from the
  Device Admin broadcast may be refused (`ForegroundServiceStartNotAllowedException`) depending
  on OS version, OEM, and recent app usage. `CaptureService` catches this and bails out rather
  than crashing. The in-app **test capture** (started from the open app) is not affected. This is
  the single biggest reliability caveat and there is no fully reliable workaround on modern Android.
- **Camera from a background foreground service (Android 14).** Requires the `camera`
  foreground-service type (declared) and granted CAMERA permission; even so, some OEMs restrict it.
- **Screen-off / dark photos.** With the screen off, the front camera has no illumination, so the
  photo may be very dark. Camera2 still captures, but quality varies by device.
- **"Allow all the time" location.** Without background location granted, a fix taken after a
  failed unlock will often be null; the incident is still recorded with the photo.
- **OEM battery killers.** Xiaomi/Samsung/Oppo/etc. have aggressive app-killing beyond stock
  battery optimization; "ignore battery optimization" helps but isn't a guarantee.
- **Device Admin is legacy.** The failed-unlock callback still works but the Device Admin API is
  de-emphasized by Google. There is no non-admin API that reports failed unlock attempts.
- **Drive upload needs network at capture time.** If the phone is offline when an incident fires,
  the upload fails; the incident is still saved locally and the failure is recorded in `meta.json`
  (`driveError`). There is no automatic retry queue — re-run a test capture while online to verify.
- **Drive re-consent.** If Google later invalidates the cached grant, an upload can come back as
  `needs_reconsent`; open the app and tap Connect again.
- **`drive.file` scope only.** The app can only see/manage files it created, by design — it cannot
  read the rest of your Drive.
- **No audio.** Intentional (see above).

## Android-only

This is an Android project. An `ios/` folder exists from the React Native template but the
security features are Android-specific and iOS is not supported or built.
