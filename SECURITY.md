# Security policy

## Supported versions

The 0.6.0 source is a beta candidate, not an audited production release. The maintained branch is `main` once the maintainer has accepted and tested the changes.

## Report a vulnerability

Use GitHub's private vulnerability reporting feature if enabled. If it is unavailable, contact the repository maintainer privately and ask for a secure reporting channel. Do not post SMS, bank details, PINs, API keys, backups or financial data in public issues. Use synthetic examples.

Provide the affected version, Android version, impact, and minimal reproduction steps. Do not test against other users or third-party systems without authorization. The maintainer should coordinate disclosure and publish a fix or mitigation when available.

## Threat model and release gates

App lock is an interface access control, separate from the SQLCipher-encrypted local database. The database key is wrapped by Android Keystore and is available to background application code. XLSX and CSV are plaintext exports. Encrypted backups provide authenticated encryption, not recovery of a lost password. Device compromise, launcher cache, SMS sender spoofing and online lookup disclosure remain risks. See `docs/RELEASE_0.6.0.md` for the release gates. Do not treat passing unit tests or a dependency update bot as a security audit.
