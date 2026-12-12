# Privacy

This document describes what version 1.0.0 does with your data. The code is public, so you can check everything yourself.

## Data the app reads and stores

- **SMS**: the app only reads messages from the senders you entered in the settings. From each payment SMS it stores amount, merchant, date and category. **It does not store the SMS text**; it only keeps a deduplication key (SHA-256) so the same message is not imported twice.
- **Cash expenses, notes, custom categories, wallet and budget**: entered by you and stored on the phone.
- Transaction records, learned rules, custom categories, cash entries, recurring expenses, category limits and deleted-SMS tombstone keys are stored in a local SQLCipher database (AES-256). A tombstone is only the deduplication key of a deleted SMS expense, kept so the message is not imported again; it contains no SMS text. A random per-install passphrase is wrapped using Android Keystore and stored only in authenticated encrypted form. The optional app lock gates the user interface independently; background SMS import can still use the key. Preferences and exports are not all encrypted by SQLCipher. This does not guarantee protection on a rooted or compromised device.

## Network

- Spese declares **no `INTERNET` permission** and makes no network requests. Merchant recognition happens entirely on the device.
- The app does not read other apps' notifications. Automatic expenses come only from SMS sent by the senders you authorize.
- No telemetry, no advertising, no account.
- Obsolete preferences left by previous installations are deleted on launch; they are never used.

## Export and backup

- XLSX and CSV exports are manual and unencrypted. The app warns before saving; merchant names and notes can be omitted. CSV neutralizes formula-like fields, though no CSV mitigation covers every consumer. Excel user text is written as literal inline strings.
- Encrypted `.stbackup` files use AES-256-GCM and PBKDF2-HMAC-SHA256 (600,000 iterations) with independent random salt and nonce. The password is not stored. The backup format includes recurring expenses, category limits, SMS tombstones, budgets, authorized SMS senders, selected currency and restorable app preferences; backups in older formats still restore with default preferences. Restore is limited to empty databases and replaces restorable preferences (including forgetting any remembered backup-folder permission); PIN, biometric configuration, permission consents and storage permissions are not restored or granted.
- Storage destinations may be local or provided by cloud apps. A chosen folder URI permission is retained until removed. No automatic backup scheduling is implemented.
- Android's automatic backup is turned off: the system does not copy your data to the cloud. As a consequence, if you change phone, your data is not transferred automatically.

## Other

- Screenshots and the recent-apps preview are blocked by default (`FLAG_SECURE`); you can turn the protection off in the settings.
- Widgets hide amounts and names by default. With app lock enabled all widgets are redacted regardless of lock session. Your phone's launcher may still keep older widget previews.
- App PIN verification is salted PBKDF2 plus a non-exportable Keystore HMAC key. PIN failures are rate limited. Strong biometric unlock is bound to an auth-per-use, non-exportable Android Keystore signing key through `CryptoObject`, and the key is invalidated when a new biometric is enrolled, so biometrics must then be reactivated after PIN entry. No biometric data is stored by Spese.

For residual risks and known limits see [docs/TECHNICAL_NOTES.md](docs/TECHNICAL_NOTES.md) and [docs/RELEASE_1.0.0.md](docs/RELEASE_1.0.0.md).

