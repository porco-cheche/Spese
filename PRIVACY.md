# Privacy

This document describes what version 0.6.0 beta candidate does with your data. The code is public, so you can check everything yourself.

## Data the app reads and stores

- **SMS**: the app only reads messages from the senders you entered in the settings. From each payment SMS it stores amount, merchant, date and category. **It does not store the SMS text**; it only keeps a deduplication key (SHA-256) so the same message is not imported twice.
- **Cash expenses, notes, custom categories, wallet and budget**: entered by you and stored on the phone.
- Transaction records, learned rules, custom categories and cash entries are stored in a local SQLCipher database (AES-256). A random per-install passphrase is wrapped using Android Keystore and stored only in authenticated encrypted form. The optional app lock gates the user interface independently; background SMS import can still use the key. Preferences and exports are not all encrypted by SQLCipher. This does not guarantee protection on a rooted or compromised device.

## Network

- The app declares the `INTERNET` permission for two features that are **optional and off by default**:
  - looking up the type of a merchant on **Wikidata**, only after explicit consent in the settings;
  - looking up a merchant on **Google Places**, experimental, only on request for a single transaction and with a personal key that you enter yourself.
- With these features off, the app makes no network requests. The SMS receiver never uses the network.
- When a lookup is active, only the merchant name is sent (taken from clearly delimited SMS fields), never amounts, dates or card numbers. The contacted service sees the searched name and your IP address.
- No telemetry, no advertising, no account.

## Export and backup

- XLSX and CSV exports are manual and unencrypted. The app warns before saving; merchant names and notes can be omitted. CSV neutralizes formula-like fields, though no CSV mitigation covers every consumer. Excel user text is written as literal inline strings.
- Encrypted `.stbackup` files use AES-256-GCM and PBKDF2-HMAC-SHA256 (600,000 iterations) with independent random salt and nonce. The password is not stored. Restore is limited to empty databases; PIN, biometric configuration, online consent, SMS sender settings and storage permissions are not restored.
- Storage destinations may be local or provided by cloud apps. A chosen folder URI permission is retained until removed. No automatic backup scheduling is implemented.
- Android's automatic backup is turned off: the system does not copy your data to the cloud. As a consequence, if you change phone, your data is not transferred automatically.

## Other

- Screenshots and the recent-apps preview are blocked by default (`FLAG_SECURE`); you can turn the protection off in the settings.
- Widgets hide amounts and names by default. With app lock enabled all widgets are redacted regardless of lock session. Your phone's launcher may still keep older widget previews.
- App PIN verification is salted PBKDF2 plus a non-exportable Keystore HMAC key. PIN failures are rate limited. Strong biometric authentication uses AndroidX; no biometric data is stored by Spese.

For residual risks and known limits see [docs/TECHNICAL_NOTES.md](docs/TECHNICAL_NOTES.md) and [docs/RELEASE_0.6.0.md](docs/RELEASE_0.6.0.md).
