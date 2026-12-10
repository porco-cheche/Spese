# Changelog

Notable changes to Spese (formerly SpeseTracker), in reverse chronological order. Versions marked as beta are pre-release or development builds. Detailed release and testing notes are available in [docs/](docs/).

## 0.6.0-beta.4 — Onboarding and navigation

### Added

- Three-step first-launch setup, covering language and currency, bank SMS import, and optional PIN and biometric protection.
- Guided SMS sender configuration, permission requests and initial import of supported EUR transactions from the last 90 days. SMS setup can be skipped.

### Changed

- Each main panel and settings submenu retains its scroll position during normal navigation. Settings search text is preserved when returning to the index.
- Navigation animations now affect the bottom bar icons instead of fading or sliding entire screens.
- The transactions section in Settings is now called **Bank SMS & transactions**, with a dedicated icon.
- Updated English and Italian translations for the new onboarding flow.

### Updating

No database schema, encryption, SMS parser or dependency changes in this build. Updating from beta.3 does not require resetting the database, provided the APK has a compatible signing certificate. Users upgrading from beta.2 or earlier should read the breaking-change notice below.

## 0.6.0-beta.3 — Encrypted storage and settings (development build)

### Added

- SQLCipher-encrypted local database, enabled by default even when app locking is disabled. A random per-installation passphrase is protected by Android Keystore.
- Searchable settings categories and dedicated submenus, including a security overview and separate backup and export tools.
- Android instrumentation test covering encrypted database creation, reopening, header inspection and wrong-key rejection.

### Changed

- Renamed SpeseTracker to Spese. The Android application ID remains `dev.spese.tracker`.
- Separated settings navigation from the main interface and updated English and Italian resources.

### Breaking change

The previous plaintext database is not automatically migrated or deleted. If detected, it blocks access until app storage is explicitly reset. To preserve data, create a password-encrypted `.stbackup` in beta.2, keep it outside the app's private storage, and restore it into a fresh encrypted database. Clearing app storage or uninstalling deletes local data and preferences.

Database encryption protects stored database files, not all preferences, external exports or a compromised device. Ordinary Excel and CSV exports remain unencrypted.

## 0.6.0-beta.2 — UI and security polish

- Added subtle panel transitions and a progress indicator during PIN verification without weakening the cryptographic parameters.
- Improved session handling to ignore authentication callbacks from stopped activities.
- Expanded English and Italian localization, improved widget labels and addressed selected lint warnings.
- Added tools to inventory resolved runtime dependencies and check them against the OSV advisory database.

No database or backup format migration in this build.

## 0.6.0 — Initial beta candidate (development build)

- Added native Excel (.xlsx) export, improved CSV injection protection, and optional merchant names and notes in exports.
- Introduced password-encrypted portable backups and restore into an empty database.
- Added an independent app PIN, optional strong biometric authentication, automatic background locking and widget privacy controls.
- Introduced first-launch setup, currency-specific ledgers and partial English/Italian localization.
- Added experimental English-language EUR SMS parsing, CI lint and checksum checks, a security policy and automated dependency update configuration.
- Migrated Room schema from version 3 to 4, preserving existing amounts as EUR.

This entry describes the initial beta candidate, not the final stable 0.6.0 release.

## 0.5.0 — Wallet and personalization (beta)

- Added Card and Cash tabs, quick expense entry, a cash wallet with an opening balance and adjustments, and an estimated cash balance.
- Added a full-screen transaction editor and custom categories with icons and colors.
- Introduced payment-method filters in statistics and guided review and merging of possible duplicate manual and SMS transactions.
- Added system, light and dark themes, dynamic colors, an adaptive icon, five home screen widgets and demo mode.
- Enabled screenshot protection (`FLAG_SECURE`) by default.
- Migrated Room schema from version 2 to 3.

### Subsequent English-interface update

The app interface, notifications, widgets and documentation were translated into English. CSV column names and values were translated, and dates and currency formatting were adapted to the device's locale. Existing internal category identifiers and merchant placeholders were retained for compatibility, with translated labels in the UI.

## 0.4.0 — Optional hybrid recognition

- Improved bank SMS parsing, including `Importo:` and `per: ... Info:` formats, and excluded declined or cancelled transactions.
- Added reanalysis of existing transactions and optional online merchant recognition via Wikidata and experimental Google Places, disabled by default.
- Migrated Room schema from version 1 to 2.

## 0.3.0 — Offline categories

- Added an offline merchant dictionary with more than 250 expressions and recognition rules learned from user corrections.

## 0.2.0 — Statistics and filters

- Introduced a budget overview and spending projection, searchable and filterable transactions, and monthly statistics with a chart.
- Added a settings panel, a new icon and light/dark theme support.

## 0.1.0 — First version

- Initial bank SMS import, cash expense tracking with reminders, monthly budgets and CSV export.
