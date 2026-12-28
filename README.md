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
- **Medicines** — add/edit medicines with dosage, category, time, repeat weekdays, notes, stock,
  low-stock threshold and as-needed flag; refill or delete with history.
- **History** — 7-day adherence chart, 30-day totals and a read-only activity log.
- **Reliable reminders** — exact `AlarmManager` alarms re-arm after firing and are restored after
  reboot, app update, time or timezone changes. A *Keep reminders reliable* dialog helps with
  Android battery optimisation / exact-alarm permissions and OEM autostart (HyperOS, MIUI, Meizu).
- **Category time windows** — Morning 5–11, Afternoon 12–16, Evening 17–20, Night 21–4 (wraps
  midnight); reminder time is kept inside the selected category.
- **Private by design** — all data stays in the local Room database and no `INTERNET` permission is
  requested.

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
app/src/main/java/com/example/pillreminder/
  MainActivity.kt, PillApp.kt
  data/      Pill, DoseLog, Room DAO/database and repository
  receiver/  Alarm scheduling, notifications and boot receiver
  ui/        Compose screens, dialogs, view model and Material 3 theme
  util/      Schedule, formatting and adherence helpers
app/src/test/  JVM + Robolectric unit/UI/screenshot tests
docs/          GitHub Pages site and screenshots
scripts/       Release signing/backup scripts and emulator helper
```

</details>

## Known limitations

- One dose log per medicine per calendar day (one scheduled time per medicine).
- As-needed medicines have no alarms and are logged manually from Today.
- Database schema changes use a destructive fallback, so future migrations may reset data.

## License

[MIT](LICENSE)
