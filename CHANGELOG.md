# Changelog

Notable changes to Spese, in reverse chronological order. Detailed release notes are available in [docs/](docs/).

## 1.0.0 — 2026-12-12

First public release.

### Features

- Automatic expense tracking from bank SMS, limited to authorized senders, with import of existing messages and recording of new ones.
- Manual card and cash expenses, cash wallet, custom categories, duplicate detection and deleted-SMS tombstones so re-importing does not resurrect deleted expenses.
- Fully offline merchant recognition that learns from corrections; no `INTERNET` permission, no account, no telemetry, no advertising.
- Monthly budgets, category limits, recurring expenses with idempotent monthly generation, spending projections and statistics.
- Currency-specific ledgers, paged transaction history (30 per page), home screen widgets and reminders.
- Welcome-screen restore of an encrypted backup on first launch.
- English and Italian interfaces, light and dark themes, Material You dynamic colors.

### Security and backup

- Local SQLCipher database (AES-256) with a random passphrase wrapped by Android Keystore; no plaintext fallback.
- Optional app PIN with rate limiting and fail-closed lock state.
- Biometric unlock cryptographically bound to an auth-per-use Android Keystore signing key via `CryptoObject`; enrolling a new fingerprint invalidates the key.
- Complete password-encrypted `.stbackup` backups (AES-256-GCM, PBKDF2-HMAC-SHA256): ledger, recurring expenses, category limits, budgets, deleted-SMS tombstones, authorized SMS senders, selected currency and restorable preferences. Restore replaces residual preferences. PIN, biometrics and permission consents are never included or restored.
- CSV export with formula-injection mitigation and ordinary XLSX export; both are plaintext.

### Distribution

- F-Droid store metadata in English and Italian and a draft fdroiddata recipe are prepared in this repository; submission is in preparation and the app is not yet listed on F-Droid.
