# Security policy

## Supported versions

Version 1.0.0 is the supported release. It has not undergone an independent security audit. The maintained branch is `main`; older versions are not supported.

## Report a vulnerability

Use GitHub's private vulnerability reporting feature if enabled. If it is unavailable, contact the repository maintainer privately and ask for a secure reporting channel. Do not post SMS, bank details, PINs, API keys, backups or financial data in public issues. Use synthetic examples.

Provide the affected version, Android version, impact, and minimal reproduction steps. Do not test against other users or third-party systems without authorization. The maintainer should coordinate disclosure and publish a fix or mitigation when available.

## Threat model and release gates

App lock is an interface access control, separate from the SQLCipher-encrypted local database. The database key is wrapped by Android Keystore and is available to background application code. XLSX and CSV are plaintext exports. Encrypted backups provide authenticated encryption, not recovery of a lost password. Device compromise, launcher cache and SMS sender spoofing remain risks. Spese declares no `INTERNET` permission and does not read other apps' notifications. See `docs/RELEASE_1.0.0.md` for this release's test notes and known limits. Do not treat passing unit tests or a dependency update bot as a security audit.
