## 0.6.0-beta.2 — UI and security polish

## 0.6.0-beta.3 (development build)

- Rename the app to Spese; retain the Android application ID.
- Introduce SQLCipher encrypted storage and an Android Keystore-wrapped random database key.
- Rebuild Settings as searchable categories; separate backup, export, currency and app-lock tools.
- Block opening the legacy plaintext database; clean installation or explicit app storage reset is required.
- Add an Android instrumentation test for encrypted database round-trip, header and wrong-key rejection.


- Subtle 180 ms panel transitions and PIN verification progress indicator; unchanged cryptographic parameters.
- Ignore authentication callbacks from a previous stopped activity; keep lock boundary immediate.
- Expanded English/Italian localization, widget labels and targeted lint cleanup.
- Optional resolved runtime dependency inventory and OSV advisory check; dependency versions unchanged.
- No database or backup format migration. Native encrypted XLSX and SQLCipher remain pending.

## 0.6.0 — Security & Internationalization (beta candidate)

- Native XLSX export and hardened CSV export, optional merchant names and notes.
- Password-encrypted portable logical backups and empty-database restore.
- App PIN, optional strong biometric unlock, immediate background lock and widget redaction.
- First-launch setup, currency-specific ledgers, partial English/Italian localization.
- Room v3 to v4 migration; all previous amounts remain EUR.
- Experimental English EUR SMS parsing; CI lint and checksums, security policy and dependency update configuration.
- Pending: native Excel password encryption, SQLCipher, full localization and Android device validation.

# Changelog

Full notes for each version are in [docs/](docs/).

## Unreleased — English interface
- The whole app interface, notifications and widgets are now in English.
- CSV export uses English column names and values (`date,amount,merchant,category,type,source,note`).
- Dates and currency follow the phone's language and region instead of always using Italian formats.
- Internal category IDs (`Spesa`, `Altro`, ...) and placeholder merchant names (`SCONOSCIUTO`, ...) stay Italian so existing data keeps working; the UI shows English labels for them.
- All documentation translated to English.

## 0.5.0 — Wallet and personalization (beta)
- Home with Card/Cash tabs, quick entry and estimated cash balance.
- Full-screen transaction editor (amount, method, merchant, category, date, notes).
- Custom categories with icon and color.
- Statistics filterable by Card/Cash.
- Possible-duplicate detection between manual expenses and SMS, with guided merge.
- Cash wallet with opening balance and adjustments.
- System/Light/Dark theme, dynamic colors, adaptive icon.
- Five home screen widgets.
- Screen protection (`FLAG_SECURE`) on by default and a demo mode.
- Database migration 2→3.

## 0.4.0 — Optional hybrid recognition
- More precise SMS parser (`Importo:`, `per: ... Info:`), skipping declined or cancelled messages.
- Re-analysis of existing transactions.
- Optional lookup on Wikidata and, experimentally, Google Places (off by default).
- Database migration 1→2.

## 0.3.0 — Offline categories
- Local dictionary of more than 250 expressions to recognize merchants without the Internet.
- Rules learned from the user's corrections.

## 0.2.0 — Statistics and filters
- Home with budget and projection, transaction list with search and filters, monthly statistics with chart.
- Settings, new icon, light/dark theme.

## 0.1.0 — First version
- Reads bank SMS, cash expenses with reminders, monthly budget, CSV export.
