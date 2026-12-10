# Spese 0.6.0-beta.4 — navigation and onboarding

No schema, encryption, SMS parser, package ID or dependency changes. No data reset is required when updating a working beta.3 installation with the same signing key. Existing users keep their onboarding-complete preference. Use a disposable clean installation to test the first-launch flow.

## Device checks

- Scroll down in Settings, open About or Privacy, then return using the in-app button and Android Back. The index should retain its scroll offset and search text. Switch tabs and return; each main panel should retain its own list position. The lock boundary and session resets are unchanged.
- Switch the four bottom navigation tabs: the icon selection animates, but the content no longer fades or slides. Check both system animation scales (normal and disabled).
- Fresh installation: verify welcome, currency/language, SMS setup, and optional PIN/biometrics screens in English and Italian, including dark theme, keyboard, small screens and back navigation.
- Skip SMS setup without granting permissions; confirm manual transactions work and onboarding is not repeated on subsequent launches. Existing permissions and senders are not erased by skipping.
- On a disposable test ledger, enter an exact bank sender, approve both permissions, and verify import of compatible EUR messages from the last 90 days. Repeat import to confirm deduplication. Deny both permissions, or grant only one: verify status and ability to continue. Only an explicit import action saves the sender field and requests missing permissions.
- Choose another ledger currency: the SMS step should still explain that imported expenses are EUR. Confirm imported EUR entries appear in the EUR ledger.
- Enable a PIN during setup, return from the Security activity, authenticate if requested, complete setup. Test reboot, SMS reception, widgets and persistence of existing encrypted records on an in-place update.

The local standalone JVM and SQLite checks do not compile Compose or verify runtime UI behavior. Run `gradlew.bat testDebugUnitTest lintDebug assembleDebug` with JDK 17 and test on a device before distribution.
