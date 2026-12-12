# Technical notes

Spese is an Android app written in Kotlin / Jetpack Compose / Material 3.
It records card expenses from bank SMS and cash expenses, entirely
offline: the manifest declares no `INTERNET` permission, the app does
not read other apps' notifications, and automatic expenses come only
from SMS sent by authorized senders.

## Storage and security

- Room over SQLCipher (AES-256); a random per-install passphrase is
  wrapped with a non-exportable Android Keystore key (AES-256-GCM) and
  stored in `noBackupFilesDir`. There is no plaintext fallback.
- Amounts are integer cents. SMS deduplication uses a SHA-256 key over
  sender, body and timestamp; deleted SMS expenses leave a tombstone
  key so re-importing the inbox does not resurrect them. SMS text is
  not stored.
- Recurring expenses and category limits live in the encrypted
  database with stable IDs; monthly generation is atomic and idempotent
  via a unique (recurringId, yearMonth) marker.
- App lock is fail-closed with a separate marker. PIN verification is
  salted PBKDF2 plus a Keystore HMAC key, rate limited. Biometric
  unlock uses `CryptoObject` with an auth-per-use Keystore signing key
  invalidated by new biometric enrollment; the authenticated key must
  sign a random challenge that is verified before unlocking.
- Encrypted `.stbackup` backups use AES-256-GCM with
  PBKDF2-HMAC-SHA256 (600,000 iterations), random salt and nonce and an
  authenticated header. Restore is limited to an empty ledger, replaces
  restorable preferences, and never restores PIN, biometrics or
  permission consents. Backups in older formats restore with default
  preferences.
- Obsolete preferences left by previous installations are deleted on
  launch.

## Known limits

- No in-app recovery mode if the database, key envelope or Keystore key
  becomes unreadable.
- SMS identity is based on sender, exact body and timestamp; live and
  inbox-import timestamps can differ in edge cases.
- The full ledger for the active currency is loaded in memory for
  totals and statistics; the transaction list is paged for display.
- `targetSdk 34` and 2024-era dependencies.

## Checks

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 tools/migration_check.py
```

GitHub Actions runs build, lint, unit tests and the SQLite migration
checks. These complement, rather than replace, testing on a real
device.
