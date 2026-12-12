# Spese 1.0.0 — release notes

`versionCode 13`, `versionName 1.0.0`, released 2026-12-12. First public
release. F-Droid submission is in preparation; the app is not yet listed
there (see [FDROID.md](FDROID.md)).

## Highlights

- **Bank SMS tracking, offline.** Expenses are recorded from SMS sent by
  authorized senders only; the app declares no `INTERNET` permission,
  reads no other apps' notifications and stores no SMS text.
- **Encrypted local storage.** SQLCipher database with a random
  passphrase wrapped by Android Keystore and no plaintext fallback.
- **App lock.** Optional PIN with rate limiting and fail-closed state;
  biometric unlock is bound to an auth-per-use Keystore signing key via
  `CryptoObject`, and enrolling a new fingerprint invalidates the key.
- **Complete encrypted backups.** Password-encrypted `.stbackup` files
  include the ledger, recurring expenses, category limits, budgets,
  deleted-SMS tombstones, authorized SMS senders, selected currency and
  restorable preferences. Restore works from the welcome screen and from
  Settings, replaces residual preferences, and never restores PIN,
  biometrics or permission consents.
- **Everyday use.** Paged transactions, budgets and projections,
  statistics, widgets, reminders, CSV/XLSX export, English and Italian.

## Updating

- Create and verify an encrypted `.stbackup` before updating, and keep
  it outside the app's private storage.
- Android requires the same signing certificate for in-place updates, so
  a debug APK cannot update a release-signed installation.
- Backups in older formats still restore, with default preferences.

## Tests performed

- GitHub Actions CI: unit tests (SMS parser, backup round-trip and
  validation, biometric gate logic, pagination), lint, debug build and
  SQLite migration checks.
- Maintainer device test on Android 17 with Italian EUR bank SMS:
  update in place, PIN and bound biometric unlock, backup and restore.

## Known limits

- No in-app recovery mode if the database, key envelope or Keystore key
  becomes unreadable; an encrypted backup kept outside the app remains
  the recovery path.
- `targetSdk 34` and 2024-era dependencies; Android target/dependency
  updates, edge-to-edge, R8/shrink verification and 16 KB page-size
  checks for SQLCipher remain future work.
- Tested mainly on the maintainer's device with Italian EUR bank SMS;
  other banks and formats may need parser work. English EUR support is
  experimental.
- No independent security audit. CSV/XLSX exports are plaintext.
- F-Droid blockers are procedural: real screenshots with fake data, the
  binary `icon.png` in the metadata folders, license/email/signing
  decisions, and the tagged commit hash in the fdroiddata recipe.

## Publication steps

1. Tag the release commit `v1.0.0`.
2. Publish a GitHub Release from the tag with the release-signed APK
   (signed by the maintainer) and its SHA-256 checksum.
3. Complete the F-Droid decisions and assets, insert the tagged commit
   hash into the fdroiddata recipe, and open the
   "New App: dev.spese.tracker" merge request on GitLab.
