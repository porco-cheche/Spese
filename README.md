# Spese

Spese is an open-source Android app that automatically tracks card expenses from bank SMS messages and lets you manage cash spending, budgets and transaction history. It is designed to work locally, without an account, advertising or a cloud backend.

**Current version: 0.6.0-beta.4 (pre-release)** — [Download from GitHub Releases](../../releases).

<!-- Add current screenshots here when available. -->

## Features

- Automatic expense tracking from bank SMS, limited to the senders you authorize. You can import existing messages or record new transactions as they arrive.
- Manual card and cash expenses, a cash wallet, custom categories and duplicate detection.
- Offline merchant recognition that learns from your corrections, with optional online lookups.
- Monthly budgets, spending projections, comparisons and statistics by category and payment method.
- Currency-specific ledgers, home screen widgets and reminders.
- Encrypted local storage, optional app PIN and biometric authentication, and password-encrypted backups.
- Excel (.xlsx) and CSV export, English and Italian interfaces, light and dark themes, and Material You dynamic colors on Android 12 and later.

## What's new in 0.6.0-beta.4

Previously known as SpeseTracker, the app is now simply called Spese. The local database is encrypted by default using SQLCipher and a per-installation key protected by Android Keystore.

Settings have been reorganized into searchable categories with dedicated submenus. Scroll positions are preserved when navigating back, and animations now focus on the bottom navigation icons rather than entire screens.

The first-launch setup has also been redesigned to make SMS import easier to discover and configure. Manual expense tracking remains available without granting SMS permissions.

## Getting started

Download the APK from [Releases](../../releases). Verify its source and signature before installing. If Android or Google Play Protect displays a security warning, investigate it before proceeding.

On first launch, choose your currency and, if desired, configure SMS import. Enter the exact sender name used by your bank (as shown in your messaging app), then grant the requested permissions. Spese can import compatible EUR payment messages from the last 90 days and record new messages from authorized senders. You can skip this step and configure it later under **Settings → Bank SMS & transactions**.

The final setup step lets you configure an optional PIN and biometric authentication. Database encryption is enabled even if you leave app locking disabled.

## Privacy and security

Transaction records are stored in a local SQLCipher database with AES-256 encryption. A randomly generated database passphrase is protected using a separate Android Keystore key. There is no fallback to an unencrypted database.

Spese does not retain the full text of imported SMS messages. It stores transaction details and a deduplication key. There is no telemetry, advertising or mandatory account. Online merchant recognition through Wikidata or the experimental Google Places integration is optional and disabled by default; enabling a lookup sends the merchant name to the relevant service.

Portable `.stbackup` files are password-encrypted using AES-256-GCM. Ordinary Excel and CSV exports are **not encrypted**. Database encryption does not cover every preference, the original SMS in your messaging app, or external copies of exported data. It protects stored database files, but does not guarantee security on a compromised device. The app has not undergone an independent security audit.

See [Privacy policy](PRIVACY.md) and [Security policy](SECURITY.md) for details.

## Updating

**Important for users of beta.2 or earlier:** the transition to encrypted storage introduced in beta.3 is a breaking change. The old plaintext database is not automatically migrated or deleted. If it is detected, Spese will require an explicit reset before using the new database.

If your installed version supports encrypted backups, create a `.stbackup` file, keep it outside the app's private storage and verify it before resetting the app. You can restore the backup into an empty database. If you only have CSV export, remember that it is not a restorable backup. Clearing app storage or uninstalling deletes local data and preferences.

Updates from a working beta.3 installation do not require a database reset. Android requires the same compatible signing certificate for in-place updates. The application ID remains `dev.spese.tracker` despite the name change.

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

Spese is currently in beta and is distributed through GitHub Releases. SMS permissions are central to the app's functionality, and Android may restrict these permissions for sideloaded applications.

F-Droid distribution is planned, but the app is not yet listed there. Before the stable 0.6.0 release, the project aims to improve security testing, review permissions and dependencies, and complete the remaining backup and export work. Password-protected Excel export and automatic encrypted backups are not yet implemented.

## Documentation and contributions

- [Changelog](CHANGELOG.md)
- [Beta.3 storage and settings notes](docs/RELEASE_0.6.0-beta.3.md)
- [Beta.4 device test plan](docs/BETA4_TEST.md)
- [Technical notes](docs/TECHNICAL_NOTES.md)
- [Contributing](CONTRIBUTING.md)

Bug reports, translations, support for additional bank SMS formats and code contributions are welcome. For security vulnerabilities, follow [SECURITY.md](SECURITY.md).

## License

Spese is released under the GNU General Public License v3.0. See [LICENSE](LICENSE) for the full license text.
