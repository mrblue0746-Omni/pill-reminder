# Changelog

## v1.2.0 — 2026-12-28

- Added French, German, Portuguese, Italian and Hindi translations (seven languages total),
  including the full UI, notifications, widget and settings.
- Added appearance settings: light, dark or follow system, plus optional Material You dynamic
  colours on Android 12 and newer.
- Fixed the backup dialog occasionally reporting a password mismatch for password-less backups;
  the confirmation field only appears when a password is entered.
- App lock now activates immediately whenever the app leaves the foreground — pressing Back,
  switching apps or turning the screen off — and also right after enabling the PIN in Settings.
- Changing the app language, theme or dynamic colour setting now applies live without recreating
  the Activity, so it neither triggers the PIN lock nor flashes the screen.
- Fixed a crash when opening Settings or changing language after live localisation by preserving
  the Activity result registry for the backup/restore file pickers.

## v1.1.0 — 2026-12-28

- Local backup and restore to a file chosen with Android's Storage Access Framework: plain JSON or
  password-encrypted with AES-256-GCM (PBKDF2-HMAC-SHA256), with replace-all or merge restore.
- Multiple daily doses per medicine (for example 08:00 and 20:00), each logged independently with
  undo support and preserved through a real Room 4 → 5 migration.
- Stock forecasting and daily refill reminders with a low-stock threshold and separate notification
  channel.
- Home-screen widget showing today's date, dose progress, next or due dose and refill warnings, with
  tap-to-open Today and a refresh action.
- Shareable CSV and PDF adherence reports covering 7 or 30 days, generated offline on-device.
- Optional app lock with a locally hashed 4–8 digit PIN, accessibility improvements and per-app
  language selection (English and Español).
- Release builds now use `com.omnipill.app`; debug builds use `com.omnipill.app.debug` so they can
  be installed alongside a release build.

## v1.0.0 — 2026-12-28

- Initial public release of Pill Reminder & Tracker.
- Today, Medicines and History tabs with dose logging, undo, refill and adherence summaries.
- Exact alarms, notification actions (Take / Skip / Snooze) and reboot/time-change rescheduling.
- Category-based time windows, as-needed medicines and inventory/low-stock tracking.
- Reliability help dialog for exact alarms, battery optimisation and OEM autostart.
- Offline-only Room database; no ads, tracking or network permission.
