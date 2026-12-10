# 0.6.0-beta.2 — UI and security polish

Version code 7, application ID unchanged. Database schema remains Room v4. No change to encryption parameters, backup format, online providers or SMS rules.

## Changes

- Incoming Home, Transactions, Statistics and Settings panels fade from 65% to full opacity and move 6dp into place over 180ms with Compose Animation Core (existing BOM). The navigation bar stays fixed; the outgoing panel is removed immediately. Authentication boundaries are not animated. Compose uses its motion duration scale; verify disabled animations on device.
- PIN entry displays an indeterminate progress indicator and localized status. Input and other unlock actions are disabled while verifying. PBKDF2-HMAC-SHA256 remains at 600,000 iterations. Authentication results started before Activity stop/disposal are ignored, including late biometric callbacks. No change to the PIN verifier or stored credentials.
- Localized widget labels, reminder channel, transaction filters, budget labels, SMS/import feedback, error messages and several dialogs. Filter and category identifiers remain stable. English remains the default. Export column labels remain English to preserve interoperability; user-entered and stored historical text is not translated. A device review is still needed for complete localization.
- Retain the optional telephony hardware declaration from the beta.1 manifest hotfix. Use localized manifest labels and widget text. Remove the unused legacy drawable and redundant API 26 resource qualifier. Keep the existing API 33 monochrome icon. The RemoteViews background is intentional; a narrow Overdraw annotation is used instead of removing it. API 33 locale configuration is explicitly annotated. Asynchronous writes for the non-secret onboarding flag and forgetting the backup destination; security-critical PIN preference commits unchanged.
- Optional desktop dependency inventory and OSV audit scripts. No network or dependency scanning added to the app itself. Keep existing library versions for this patch; no assertion that they are free of known vulnerabilities. Run the audit on the actual resolved dependencies before public release (see below).

## Verify on Windows

Use JDK 17, Gradle Wrapper 8.7 and the already-working repository. First save and commit the tested beta.1 changes locally. Apply the beta.2 patch with `git apply --check` then `git apply`. The patch assumes the corrected manifest with `android.hardware.telephony` optional. README is intentionally excluded because the GitHub copy previously conflicted. Merge the separate suggested README manually. The locally generated wrapper files are not changed by this patch.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
python tools/migration_check.py
.\gradlew.bat -I tools/dependency_inventory.init.gradle :app:securityDependencyInventory
python tools/check_dependencies.py build/security-dependencies.json
```

The last command sends only Maven coordinates/versions to OSV over HTTPS. Exit 0 means no matches in the queried data, 1 means matches require review, and 2 means the scan did not complete. Runtime classpaths only; this does not scan build plugins, native binaries or custom code. Check Dependabot and review Gradle/Kotlin/AGP separately. Do not ignore findings or blanket-upgrade all dependencies.

## Regression checks on Android

- Update with the same signing key without uninstalling; verify old expenses and PIN still work. Test wrong PIN, retry delay, press Home during PIN verification, return and check the app remains locked; cancel biometric prompts, rotate and retry.
- Navigate rapidly between all tabs, test back navigation, widget shortcuts, scroll/filter controls, add/edit expense and disabled system animations. Verify no real data is visible during the lock screen transition.
- Switch English/Italian; verify filter IDs still select the correct method, widget labels and budget summary. Check launcher's themed icon and refresh widgets.
- Repeat export, backup/restore on synthetic data, and widget privacy tests. SQLCipher and native password-protected XLSX remain deferred; ordinary XLSX and CSV are unencrypted. No destructive migration is included.

## Verification in preparation environment

178 existing Kotlin/JVM checks and 31 SQLite checks passed. Resource XML parsing, bilingual key and placeholder checks and patch application checked locally. No Android SDK build, device timing measurement, resolved-dependency audit or full vulnerability assessment was performed here. The previous beta compiled and was reported to work on the user's device; this new patch still needs its own build and device checks.
