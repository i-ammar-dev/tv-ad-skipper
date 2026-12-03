# TCL Ad Skipper (companion app for the TV)

A small, separate app you install **on the TV itself** (not your phone) that watches the
YouTube app's screen and taps "Skip ad" the moment it becomes clickable. No AI model, no
network calls — it reads the screen's own accessibility information, the same way a
screen reader would, and looks for a button labelled "Skip ad".

This is unrelated to the TCL Remote phone app other than sharing the same TV. You don't
need to rebuild the remote to use this.

## Build the APK
1. Install Android Studio if you don't have it already (same as for the remote app).
2. Open this `tv-ad-skipper` folder in Android Studio as its own project (not inside the
   `tcl-remote` project — it's independent).
3. Wait for Gradle to sync.
4. Build > Build Bundle(s)/APK(s) > Build APK(s). The APK lands in
   `app/build/outputs/apk/debug/app-debug.apk`.

## Install it on the TV
Android TV doesn't take APKs from USB like a phone; sideload it one of these ways:
- **ADB over Wi-Fi** (easiest if your computer and TV are on the same network): on the TV,
  turn on Developer options (Settings > About > click Build 7 times), then Network
  debugging. On your computer: `adb connect <tv-ip>` then `adb install app-debug.apk`.
- **A sideload app on the TV**, such as "Send Files to TV" or "Downloader", to fetch the
  APK from a link or your phone and install it directly on the TV.

## Turn it on
1. Open "TCL Ad Skipper" from the TV's apps row.
2. Tap "Open accessibility settings".
3. Find "TCL Ad Skipper" (or "Auto-skip YouTube ads") under Downloaded apps / Installed
   apps, and switch it on. Android will show a permission screen describing what the
   service can see — accept it.
4. Back in the app, the status line should say "Active — watching YouTube for the Skip
   button." The "Skip ads automatically" switch pauses it without revoking the permission.

## Honest limits
- Only acts while the YouTube app is the one on screen. Ads inside other apps aren't
  touched, and ads in the official TCL Channels app aren't touched either — same
  mechanism could be added later if you want.
- Can't click Skip before YouTube itself reveals it. A pre-roll with no skip option, or
  the few seconds before the Skip button appears, can't be shortened — this only removes
  the extra step of pressing it yourself once it's already clickable.
- YouTube periodically changes this button's internals. `AdSkipService.java` keeps a
  short list of label and id matches (`SKIP_TEXT_MATCHES`, `SKIP_ID_FRAGMENTS`); if
  skipping stops working after a YouTube update, that list is the first place to update.
  No real Android TV + current YouTube app was available to test this against, so the
  list is built from publicly documented button labels/ids, not verified on your TV.
- The app keeps a simple running count of ads skipped, visible on its home screen, so you
  can tell at a glance whether it's doing anything.
