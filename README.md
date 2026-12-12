<p align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Spese logo" width="128">
</p>

<h1 align="center">Spese</h1>

<p align="center">
  Privacy-first expense tracking from bank SMS — fully offline, no account, no ads.
</p>

<p align="center">
  <a href="../../releases"><img src="https://img.shields.io/github/v/release/porco-cheche/Spese" alt="Latest release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0--or--later-blue" alt="License: GPL-3.0-or-later"></a>
  <img src="https://img.shields.io/badge/platform-Android%208.0%2B-green" alt="Platform: Android 8.0+">
</p>

Spese is an open-source Android app that automatically tracks card expenses from bank SMS messages and lets you manage cash spending, budgets and transaction history. It is designed to work locally, without an account, advertising or a cloud backend.

**Current version: 1.0.0** — [Download from GitHub Releases](../../releases).

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Spese home screen" width="220">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Spese transactions" width="220">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Spese statistics" width="220">
</p>

## Features

- Automatic expense tracking from bank SMS, limited to the senders you authorize. You can import existing messages or record new transactions as they arrive.
- Manual card and cash expenses, a cash wallet, custom categories and duplicate detection.
- Fully offline merchant recognition that learns from your corrections. Spese declares no `INTERNET` permission and makes no network requests.
- Monthly budgets, spending projections, comparisons and statistics by category and payment method.
- Currency-specific ledgers, home screen widgets and reminders.
- Encrypted local storage, optional app PIN and Keystore-bound biometric authentication, and complete password-encrypted backups.
- Excel (.xlsx) and CSV export, English and Italian interfaces, light and dark themes, and Material You dynamic colors on Android 12 and later.

## What's new in 1.0.0

First public release.

- Biometric unlock is cryptographically bound to an auth-per-use Android Keystore signing key via `CryptoObject`: enrolling a new fingerprint invalidates the key and biometrics must be reactivated after PIN entry.
- Complete encrypted backups include authorized SMS senders, selected currency and restorable preferences, and restore replaces residual preferences. PIN, biometrics and permission consents are never included or restored.
- Paged transactions (30 per page), sober tab transitions and restoring an encrypted backup directly from the welcome screen.
- F-Droid store metadata and a draft fdroiddata recipe are prepared in this repository; submission is in preparation and the app is not yet listed on F-Droid.
- No network access; the app declares no `INTERNET` permission.

## Getting started

Download the APK from [Releases](../../releases). Verify its source and signature before installing. If Android or Google Play Protect displays a security warning, investigate it before proceeding.

On first launch, choose your currency and, if desired, configure SMS import — or restore an encrypted `.stbackup` directly from the welcome screen. Enter the exact sender name used by your bank (as shown in your messaging app), then grant the requested permissions. Spese can import compatible EUR payment messages from the last 90 days and record new messages from authorized senders. You can skip this step and configure it later under **Settings → Bank SMS & transactions**.

The final setup step lets you configure an optional PIN and biometric authentication. Database encryption is enabled even if you leave app locking disabled.

## Privacy and security

Transaction records are stored in a local SQLCipher database with AES-256 encryption. A randomly generated database passphrase is protected using a separate Android Keystore key. There is no fallback to an unencrypted database.

Spese does not retain the full text of imported SMS messages. It stores transaction details and a deduplication key. There is no telemetry, advertising or mandatory account. The app declares no `INTERNET` permission, contains no telemetry or advertising, and does not read other apps' notifications.

Portable `.stbackup` files are password-encrypted using AES-256-GCM. Backup format v3 includes the ledger, recurring expenses, category limits, deleted-SMS tombstones, budgets, authorized SMS senders, selected currency and restorable app preferences; restoring replaces those preferences so no residue from a previous installation remains. PIN, biometric configuration, permission consents and folder URI permissions are never included or restored, and older v1/v2 backups still restore. Biometric unlock is bound to an auth-per-use Android Keystore signing key via `CryptoObject`: enrolling a new fingerprint invalidates the key and biometric unlock must be reactivated after entering the PIN. Ordinary Excel and CSV exports are **not encrypted**. Database encryption does not cover every preference, the original SMS in your messaging app, or external copies of exported data. It protects stored database files, but does not guarantee security on a compromised device. The app has not undergone an independent security audit.

See [Privacy policy](PRIVACY.md) and [Security policy](SECURITY.md) for details.

## Updating

Create and verify an encrypted `.stbackup` before updating, and keep it outside the app's private storage. Android requires the same compatible signing certificate for in-place updates, so a debug APK cannot update a release-signed installation. If an old unencrypted database from a previous installation is detected, it is not automatically migrated or deleted: Spese requires an explicit reset before using the encrypted database, and a compatible encrypted backup can then be restored. Clearing app storage or uninstalling deletes local data and preferences. CSV export is not a restorable backup.

## Supported banks

Spese primarily supports Italian-language EUR bank SMS, with experimental English EUR support. An example of a compatible message (anonymized):

```text
Autorizzato utilizzo Carta ***XXXX Importo: 12,50 EUR, per: MERCHANT NAME. Info: XXXXXXXX
```

Formats vary between banks. If your messages are not recognized, open an issue or submit a pull request with an anonymized sample. Do not include real card numbers, account details or other personal information.

## Building from source

Requirements: JDK 17, Android SDK 34 and the included Gradle 8.7 wrapper. The app supports Android 8.0 (API 26) and later; the current target SDK is 34.

Clone or download the repository, open the project root in [Android Studio](https://developer.android.com/studio), select JDK 17 as the Gradle JDK and sync the project. Alternatively, build from the command line:

```sh
./gradlew assembleDebug
```

On Windows (PowerShell):

```powershell
.\gradlew.bat assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. Public release APKs should be signed with the project's release key.

## Testing

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 tools/migration_check.py
```

Use `gradlew.bat` on Windows. With a test device or emulator connected, run `./gradlew connectedDebugAndroidTest` to exercise the Android instrumentation tests, including the encrypted database test.

The runtime dependency graph can also be checked against the OSV vulnerability database:

```sh
./gradlew -I tools/dependency_inventory.init.gradle :app:securityDependencyInventory
python3 tools/check_dependencies.py build/security-dependencies.json
```

GitHub Actions runs build, lint and unit tests, together with the SQLite migration checks. These checks complement, rather than replace, testing on a real device. A dependency scan with no advisory matches is not a guarantee of security.

## Project status and distribution

Spese 1.0.0 is distributed through GitHub Releases. SMS permissions are central to the app's functionality, and Android may restrict these permissions for sideloaded applications.

F-Droid submission is in preparation, but the app is not yet listed there. Store metadata is prepared under `fastlane/metadata/android/`; see [docs/FDROID.md](docs/FDROID.md) for the submission checklist, the draft fdroiddata recipe and the signing trade-offs. Future work prioritizes preventing lost or duplicated transactions, updating the Android target and dependencies, and completing the F-Droid submission. Password-protected Excel export and automatic encrypted backups are not yet implemented.

## Documentation and contributions

- [Changelog](CHANGELOG.md)
- [1.0.0 release notes](docs/RELEASE_1.0.0.md)
- [Technical notes](docs/TECHNICAL_NOTES.md)
- [F-Droid submission guide](docs/FDROID.md)
- [Contributing](CONTRIBUTING.md)

Bug reports, translations, support for additional bank SMS formats and code contributions are welcome. For security vulnerabilities, follow [SECURITY.md](SECURITY.md).

## License

Spese is released under the GNU General Public License v3.0 or later (GPL-3.0-or-later). See [LICENSE](LICENSE) for the full license text.
