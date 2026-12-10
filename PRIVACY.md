# Privacy

This document describes what version 0.5.0 does with your data. The code is public, so you can check everything yourself.

## Data the app reads and stores

- **SMS**: the app only reads messages from the senders you entered in the settings. From each payment SMS it stores amount, merchant, date and category. **It does not store the SMS text**; it only keeps a deduplication key (SHA-256) so the same message is not imported twice.
- **Cash expenses, notes, custom categories, wallet and budget**: entered by you and stored on the phone.
- Everything lives in a database on the device, **not encrypted at application level**. Anyone with access to the unlocked phone can read it.

## Network

- The app declares the `INTERNET` permission for two features that are **optional and off by default**:
  - looking up the type of a merchant on **Wikidata**, only after explicit consent in the settings;
  - looking up a merchant on **Google Places**, experimental, only on request for a single transaction and with a personal key that you enter yourself.
- With these features off, the app makes no network requests. The SMS receiver never uses the network.
- When a lookup is active, only the merchant name is sent (taken from clearly delimited SMS fields), never amounts, dates or card numbers. The contacted service sees the searched name and your IP address.
- No telemetry, no advertising, no account.

## Export and backup

- CSV export is a manual action; the file is not encrypted. The app shows a warning before saving it.
- Android's automatic backup is turned off: the system does not copy your data to the cloud. As a consequence, if you change phone, your data is not transferred automatically.

## Other

- Screenshots and the recent-apps preview are blocked by default (`FLAG_SECURE`); you can turn the protection off in the settings.
- Widgets hide amounts and names by default. Your phone's launcher may still keep widget previews.

For residual risks and known limits see [docs/TECHNICAL_NOTES.md](docs/TECHNICAL_NOTES.md) and [docs/RELEASE_0.5.0.md](docs/RELEASE_0.5.0.md).
