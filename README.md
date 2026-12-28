# Pill Reminder & Tracker

[![Website](https://img.shields.io/badge/Website-GitHub%20Pages-38bdf8.svg)](https://mrblue0746-omni.github.io/pill-reminder/)
[![Latest release](https://img.shields.io/github/v/release/mrblue0746-Omni/pill-reminder?label=release)](https://github.com/mrblue0746-Omni/pill-reminder/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-teal.svg)](LICENSE)

A native Android medication reminder and tracker built with **Kotlin**, **Jetpack Compose Material 3**
and **Room**. It keeps your dose schedule on time, tracks what you took, monitors remaining stock and
summarises your adherence. Offline-first, no ads, no tracking and no network permission.

## Screenshots

| Today | Medicines | History |
| --- | --- | --- |
| ![Today](docs/screenshots/02-today.png) | ![Medicines](docs/screenshots/04-medicines.png) | ![History](docs/screenshots/05-history.png) |

## Features

- **Today** — today's doses grouped by time; mark **Taken**/**Skipped** (both undoable), log
  as-needed medicines, and see low-stock badges. Notification actions include **Take**, **Skip**
  and **Snooze 10 min**.
- **Medicines** — add/edit medicines with dosage, category, one or more daily reminder times,
  repeat weekdays, notes, stock, low-stock threshold and as-needed flag; refill or delete with
  history.
- **Refill forecasting** — predicts when stock will run out from the schedule, warns at or below the
  low-stock threshold or within 3 days, and sends a daily refill reminder.
- **History & reports** — 7-day adherence chart, 30-day totals and a read-only activity log; share
  a 7- or 30-day adherence summary as CSV or a printable PDF via Android's share sheet.
- **Home-screen widget** — shows today's progress, next or due dose and refill warnings; tap to
  open Today or refresh.
- **Backup & restore** — export all medicines, schedules, stock and history to a file you choose
  (plain or encrypted with AES-256-GCM); restore by replacing everything or merging.
- **App lock & accessibility** — optional 4–8 digit PIN lock stored as a salted PBKDF2 hash on the
  device, screen-reader headings/descriptions, and per-app language selection (English, Español,
  Français, Deutsch, Português, Italiano and हिन्दी).
- **Theme options** — choose light, dark or follow system, with optional Material You dynamic
  colours from your wallpaper on Android 12 and newer.
- **Reliable reminders** — exact `AlarmManager` alarms re-arm after firing and are restored after
  reboot, app update, time or timezone changes. A *Keep reminders reliable* dialog helps with
  Android battery optimisation / exact-alarm permissions and OEM autostart (HyperOS, MIUI, Meizu).
- **Category time windows** — Morning 5–11, Afternoon 12–16, Evening 17–20, Night 21–4 (wraps
  midnight); reminder time is kept inside the selected category.
- **Private by design** — all data stays in the local Room database and no `INTERNET` permission is
  requested. Backups and reports are only written where you choose and shared through Android's
  share sheet.

## Download

Download the latest signed APK from [GitHub Releases](https://github.com/mrblue0746-Omni/pill-reminder/releases/latest).
Requires **Android 8.0+ (API 26+)**; APK size is about **5.3 MB**.

Visit the app page: [mrblue0746-omni.github.io/pill-reminder](https://mrblue0746-omni.github.io/pill-reminder/)

## Build from source

Requirements: JDK 17 and Android SDK platform 34 / build-tools 34.0.0. Set `sdk.dir` in
`local.properties` or `ANDROID_HOME`.

```bash
git clone https://github.com/mrblue0746-Omni/pill-reminder.git
cd pill-reminder
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Permissions

- `POST_NOTIFICATIONS` — reminder notifications (requested on first launch on Android 13+).
- `SCHEDULE_EXACT_ALARM` — exact reminder timing; Android 12+ may require allowing "Alarms & reminders".
- `RECEIVE_BOOT_COMPLETED` — restores scheduled alarms after reboot / app update.

## Release builds

Pushing a `v*` tag or manually running the **Build release APK** workflow runs the unit tests and
builds a signed `app-release.apk` with the repository's release signing secrets, then publishes a
GitHub Release with `pill-reminder-<tag>.apk` attached. Signing keys and credentials are never
committed; backup/restore instructions for maintainers live in
[`scripts/release/RESTORE.md`](scripts/release/RESTORE.md).

## Project structure

<details>
<summary>Show source layout</summary>

```text
app/src/main/java/com/omnipill/app/
  MainActivity.kt, PillApp.kt
  data/      Pill, DoseLog, Room DAO/database, backup codec and repository
  receiver/  Alarm scheduling, notifications, refill checks and boot receiver
  report/    CSV/PDF adherence report builders and share-sheet helper
  security/  Local PIN hashing and app-lock storage
  ui/        Compose screens, dialogs, view model, lock gate and Material 3 theme
  util/      Schedule, formatting, adherence, stock forecast and locale helpers
  widget/    Home-screen widget snapshot, provider and updater
app/src/test/  JVM + Robolectric unit/UI/screenshot tests
docs/          GitHub Pages site and screenshots
scripts/       Release signing/backup scripts and emulator helper
```

</details>

## Known limitations

- As-needed medicines have no alarms and are logged manually from Today.
- The database uses explicit Room migrations, so future schema changes must ship a migration to
  preserve local history.

## License

[MIT](LICENSE)
