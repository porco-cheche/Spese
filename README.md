# SpeseTracker

An **open source** Android app that keeps track of your card and cash spending, designed to work **on your phone only: no account, no cloud**.

> Status: **beta (0.5.0)**. It works, but the SMS reader has only been verified against one bank SMS format, and bank SMS are currently expected in Italian: see [Supported banks](#supported-banks).

<!-- Add 3-4 screenshots here, for example:
<img src="docs/screenshots/home.png" width="240"> -->

## What it does

- **Automatic card expenses**: reads your bank's SMS (only from the senders you choose) and records amount and merchant.
- **Cash**: quick entry, a cash wallet with an estimated balance, and reminders during the day.
- **Smart categories**: recognizes many merchants offline, learns from your corrections, and lets you create custom categories.
- **Statistics**: monthly total, budget, projection, comparison with last month, breakdown by category and by payment method.
- **Possible duplicates** between a manual expense and an SMS, to confirm by hand.
- **Home screen widgets** (quick add, budget, wallet, recent transactions).
- **CSV export**, light/dark theme and dynamic colors (Android 12+).

## Privacy in short

Your data stays in a database on your phone. There is no telemetry and no advertising. Online merchant recognition is **optional and off by default**. Details in [PRIVACY.md](PRIVACY.md).

## How to build it

1. Install [Android Studio](https://developer.android.com/studio).
2. Download the project (**Code → Download ZIP** on GitHub, or `git clone`) and open it with `File > Open`, choosing the folder that directly contains `settings.gradle.kts`.
3. In `Settings > Build, Execution, Deployment > Build Tools > Gradle`, set **Gradle JDK = 17** (jbr-17).
4. Wait for the Gradle sync (the first time it downloads several libraries), connect your phone with USB debugging on, and press ▶.

Requirements: Android 8.0 or later (minSdk 26), compileSdk/targetSdk 34, Gradle 8.7.

## First launch

Open the settings, type the **exact sender name** of your bank's SMS (as shown in your Messages app) and press *Import SMS*. With no sender configured, the app reads no messages at all.

## Installing an APK from GitHub

1. Download the APK from the [Releases](../../releases) page and allow "Install unknown apps" for your browser or file manager.
2. If Play Protect warns you, tap **More details → Install anyway**.
3. If the SMS permission is greyed out (Android 13+, and more strictly on 15+): `Settings > Apps > SpeseTracker > ⋮ > Allow restricted settings`, then grant the SMS permission.

## Supported banks

The SMS reader is currently verified on messages like this (anonymized example):

```
Autorizzato utilizzo Carta ***XXXX Importo: 12,50 EUR, per: MERCHANT NAME. Info: XXXXXXXX
```

The parser is written for **Italian-language** bank SMS. SMS formats differ from bank to bank: if yours is not recognized, **opening an issue or a pull request is the best way to help**. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Tests

```
gradle testDebugUnitTest           # checks for parser, categories, privacy, wallet
python3 tools/migration_check.py   # SQLite checks for the database migrations
```

On GitHub they run automatically on every change (`.github/workflows`). They do not replace testing on a real phone.

## Documentation

- [CHANGELOG.md](CHANGELOG.md): version history
- [docs/RELEASE_0.5.0.md](docs/RELEASE_0.5.0.md): detailed 0.5.0 notes
- [docs/TECHNICAL_NOTES.md](docs/TECHNICAL_NOTES.md): security choices, limits and residual risks

## A note on SMS permissions

Google Play heavily restricts apps that read SMS, so this app is meant to be distributed through GitHub (APK) and, in the future, F-Droid.

## License

Released under the **GNU General Public License v3.0**: you can use, study, modify and redistribute it, as long as derived versions stay open source under the same license. Full text in [LICENSE](LICENSE).
