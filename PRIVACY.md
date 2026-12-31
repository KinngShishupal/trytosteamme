# Privacy Policy — Try to Steal Me

**Effective date:** 30 December 2026

Try to Steal Me ("the app") is an anti-theft app you install on your own Android
phone. It is designed to run entirely on your device. This policy explains what
it collects, why, and where it goes.

## Summary

- The app works on your device. It does **not** send your data to any server run
  by the developer.
- It has **no analytics, no advertising, and no third-party trackers**.
- The only time data leaves your phone is if **you** turn on Google Drive backup,
  in which case captures are uploaded to **your own** Google Drive.

## What the app collects

When the phone reaches the number of failed unlock attempts you configured (or
when you run a test capture), the app records one "incident":

- A photo from the **front camera** and a photo from the **back camera**.
- A single approximate **location** (GPS) and a Google Maps link to it.
- The **date/time** and the reason (e.g. "failed unlocks").

It shows a **visible notification** every time it does this. The app does **not**
record audio or video, does not read your messages, contacts, files, call logs,
or browsing history, and does not track your location continuously — a location
is only taken at the moment of an incident.

## Where the data is stored

Incidents are saved in the app's **private storage on your device**. They stay
there until you delete them in the app or uninstall the app. No one else can read
them unless they have access to your unlocked phone.

## Optional: Google Drive backup

If you choose to connect Google Drive in the app:

- You sign in with **your own Google account** and grant the `drive.file`
  permission.
- `drive.file` lets the app create and manage **only the files it makes** (a
  `tryToStealMe` folder and the incident files inside it). It cannot see or touch
  anything else in your Drive.
- Each incident's photo and details are uploaded to that folder in **your** Drive.
- This data lives in your Google account and is governed by
  [Google's Privacy Policy](https://policies.google.com/privacy). The developer
  has **no access** to it and cannot see your Drive.
- You can **disconnect** Drive at any time in the app, and revoke the app's access
  at any time in your
  [Google Account permissions](https://myaccount.google.com/permissions).

## Permissions and why they are used

- **Camera** — take the intruder photo.
- **Location (including background)** — take a single location fix during an
  incident, which can happen while the screen is locked.
- **Notifications** — show the visible capture notification.
- **Device admin** — detect failed unlock attempts. The app uses only the
  "watch login" policy. It does **not** lock, wipe, or remotely control your
  phone.
- **Run at startup** — reset the failed-attempt counter after a reboot.
- **Ignore battery optimizations** (optional) — let the capture run reliably in
  the background.

## Data sharing

The app does **not** sell or share your data with anyone. The only recipient of
any data is **Google Drive**, and only if you turn backup on, and only into your
own account.

## Children

The app is not directed to children.

## Security

Your incidents are kept in app-private storage on your device. Protect your phone
with a strong screen lock. If you enable Drive backup, your Google account's
security protects the uploaded copies.

## Changes

We may update this policy. The effective date above will change when we do.

## Contact

Questions about this policy: shishupalsingh197@gmail.com
