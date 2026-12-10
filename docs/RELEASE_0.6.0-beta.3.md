# Spese 0.6.0-beta.3 — development handoff

The display name is Spese. The package remains `dev.spese.tracker`, version code 8, schema version 4. A compatible signing certificate is still required for Android upgrades.

## Storage

Room now uses SQLCipher Community Edition 4.12.0 (`net.zetetic:sqlcipher-android`) and `SupportOpenHelperFactory`. This version's POM uses AndroidX SQLite 2.2.0; Room 2.6.1 supplies its own compatible SQLite dependency. The version is pinned to avoid an untested simultaneous toolchain upgrade. Audit the resolved dependency graph before release. See https://github.com/sqlcipher/sqlcipher-android/tree/v4.12.0 and https://central.sonatype.com/artifact/net.zetetic/sqlcipher-android/4.12.0. AGP 8.5.2 is retained; native library extraction is enabled. Verify actual 16 KB compatibility on an appropriate device/emulator.

The database filename is `spese-encrypted.db`. A random 32-byte SQLCipher passphrase is generated per installation, wrapped under a separate non-exportable AES-256-GCM Android Keystore key, and stored atomically in `noBackupFilesDir`. No plaintext database fallback exists. The app verifies `PRAGMA cipher_version` before exposing financial UI. Existing key-envelope or database errors fail closed at startup rather than intentionally regenerating the key. Keystore hardware backing varies by device. The PIN/biometric interface lock is separate from database encryption to retain automatic SMS import. This is at-rest protection, not protection from malicious code executing with the app's privileges.

**Breaking beta update:** `spese.db` or its SQLite sidecars from earlier releases block startup; they are not automatically deleted or migrated. If you want to keep data, export an encrypted `.stbackup` in beta.2 BEFORE installing beta.3, keep the backup outside the app, and restore into a fresh beta.3 database. Otherwise, clear app storage via Android settings or uninstall and reinstall. Both reset local data and preferences. Do not promise this process is a secure physical erasure of flash storage. Do not use this reset policy for a future stable migration.

## Settings

Nine categories: General, Appearance, Security, Transactions, Budget & wallet, Backup & export, Notifications & widgets, Privacy, About. Search opens matching categories, not individual preference controls. Back returns to the index. Existing actions are retained, and the currency/security/backup/export activity is scoped to the requested area. The security overview reports local encryption only after successful database initialization. English and Italian are supported.

## Remaining work

Native password-encrypted XLSX, automatic encrypted backups, authentication-bound database mode and broader preference/cache encryption are not implemented. Ordinary XLSX and CSV exports are unencrypted and retain the existing warning. Budgets/preferences can remain outside the encrypted database; launcher widget data and bank SMS are outside its scope. No security audit has been performed. The new settings content still uses callbacks/state in MainActivity; the navigation UI is separated. No change to APK signing.

## Verify before release

1. `./gradlew testDebugUnitTest lintDebug assembleDebug` (Windows: `./gradlew.bat` or ` .\gradlew.bat`).
2. On a clean emulator with no personal data, `./gradlew connectedDebugAndroidTest`. The new test creates a separate random test database, verifies non-plaintext header, marker absence, reopen with correct key and failure with wrong key. It does not prove all security properties or exercise the production key envelope.
3. Install on Android 17 and verify clean startup, a manual expense, app restart, SMS import, cash, widgets, PIN and biometric unlock, all settings categories, language, search, backup export/restore and ordinary Excel export. For legacy test, install beta.2, create dummy data, then update with same signature; expect a reset warning, no automatic deletion.
4. Check 16 KB native support, key-envelope persistence after force-stop/restart, and failure on a damaged key envelope using a disposable emulator only. Audit dependencies again (`tools/check_dependencies.py`) and check SQLCipher's bundled native dependencies separately.

Existing local JVM suite: 178 checks passed; existing SQLite schema checks: 31 passed. These are legacy regression checks and do not exercise SQLCipher on Android. Android SDK/Gradle and remote repository access were unavailable in the preparation environment; Android compile, lint, new instrumentation test, security scan and hardware tests are pending.
