# Local test results for the 0.6.0 beta candidate

The preparation environment had Kotlin/JVM, Java and Python, but no Android SDK, Gradle installation or connected Android device.

## Executed

- `tools/run_jvm_checks.sh`: 65 category, 42 online/SMS/privacy, 19 wallet, 28 existing parser/amount/CSV, and 24 new security/currency/English SMS/XLSX checks (178 total). Passed.
- `python3 tools/migration_check.py`: 31 SQLite checks, including preservation of legacy EUR records and separation of currency ledgers. Passed.
- Independent `openpyxl` read of the synthetic generated XLSX: formula-looking merchant stays a string, numbers are numeric, Unicode and XML-sensitive text survive. Passed. This is not a real Microsoft Excel test.
- Independent Python `cryptography` PBKDF2/AES-GCM decryption of a synthetic Kotlin-produced backup envelope. Passed. Kotlin tests also reject incorrect passwords, modified headers/ciphertext/tags and truncated files.
- XML parser: 18 XML files well formed, 183 paired English/Italian string resource IDs, all Kotlin R.string references resolve by name. This is not an Android resource compiler check.
- `git diff --check`: passed.

## Not executed

Android Gradle build, lint, Room instrumentation migration and full backup/restore with a real Android database; BiometricPrompt, Keystore, app lifecycle, permission dialogs, file providers, widgets, real Excel, Android 17, release-signing and dependency vulnerability audit. CI is configured to run tests/lint/build and checksums, but has not run here. See the release notes for the full release gates.
