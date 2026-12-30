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
- No hidden exfiltration. The only off-device copy is a backup to **a folder you pick yourself**
  (e.g. a Google Drive folder, using the account already on your phone). There is no webhook,
  no third-party server, and no sign-in — the app only ever writes to the one folder you chose.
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

## Release builds (keystore, APK, AAB)

Helper scripts live in `scripts/` (and as npm scripts). Run them from the project root.

```powershell
# 1. One time — create your release signing key.
#    Writes android/app/release.keystore + android/keystore.properties (both gitignored).
npm run keystore
#    Back up BOTH files safely — losing them means you can never update the app on Play.

# 2a. Build a signed APK (sideload / direct install):
npm run release:apk
#     -> android/app/build/outputs/apk/release/app-release.apk

# 2b. Build a signed AAB (upload to Google Play):
npm run release:aab
#     -> android/app/build/outputs/bundle/release/app-release.aab
```

`android/app/build.gradle` signs the release build with `keystore.properties` when
that file exists, and falls back to the debug key otherwise (so a plain
`assembleRelease` still works for local testing). `npm run keystore` also prints the
release **SHA-1** — add it to your Google OAuth client so Drive login works in the
release build. For a Play Store upload, also add the **Play App Signing** SHA-1
(Play Console → App signing) to the OAuth client.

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

## Backup folder (optional, no setup)

Backup is **off** until you choose a location. In the app, tap **Choose** on the "Backup
folder" card — the phone's normal folder picker opens. Pick a location inside Google Drive
and tap Allow once; the app then **creates a `tryToStealMe` folder there automatically** (you
don't make it by hand). From then on, each incident is copied into its own dated subfolder —
`tryToStealMe/2026-12-30_14-05-33/photo.jpg` + `meta.json` — even while the phone is locked.

This uses Android's Storage Access Framework and the **Google account already on your phone** —
there is **no Google Cloud project, no OAuth client, no SHA-1, and no sign-in**. The app only
gets access to the one folder you pick; it cannot see anything else in your Drive. Tap **Stop
backing up** to revoke that access at any time.

You can point it at any folder a document provider exposes (a local folder, OneDrive, etc.),
not just Drive.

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
  BackupWriter.kt               # optional copy of each incident into a picked folder (SAF)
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
- **Backup depends on the picked provider.** The folder picker writes through whatever document
  provider backs the folder (Google Drive app, local storage, etc.). The Google Drive provider's
  folder picker can be a bit limited depending on the Drive app version; if a write fails it is
  recorded in `meta.json` (`backedUp: false`, `backupError`) and the incident is still saved
  locally. If Drive misbehaves, pick a local folder, or add a manual share button instead.
- **Backup needs the folder reachable at capture time.** For a Drive folder the Drive app handles
  syncing; if offline, the copy lands once connectivity returns (per the provider's behaviour).
- **No audio.** Intentional (see above).

## Android-only

This is an Android project. An `ios/` folder exists from the React Native template but the
security features are Android-specific and iOS is not supported or built.
