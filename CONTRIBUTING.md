# Contributing

Thanks for your interest! The most valuable contribution is **making your bank's SMS recognized**.

## 1. Your bank is not recognized?

Open an issue using the "Unsupported bank" template and paste an example SMS **after anonymizing it**:

- replace card digits with `XXXX`;
- replace people's names, IBANs, phone numbers, balances and codes with `X` or made-up numbers;
- keep the structure, keywords and punctuation unchanged (that is what the SMS reader needs);
- **never post real SMS** or personal data.

## 2. Want to add support for a bank yourself?

1. The SMS reader is `SmsParser` in `app/src/main/java/dev/spese/tracker/PrivacyLogic.kt`.
2. Add the (anonymized) example SMS and the expected result to `app/src/test/java/dev/spese/tracker/PrivacyChecks.kt`.
3. Change the parser until the checks pass without breaking the existing ones.
4. The merchant dictionary is in `OfflineCategories.kt`: you can add brands and categories, with a check in `CategoryChecks.kt`.

## 3. Running the tests

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
python3 tools/migration_check.py
```

(or from Android Studio: right-click `app/src/test` → *Run Tests*). Tests do not replace trying the app on a phone: if you touch the database or permissions, test the app before opening the pull request.

## 4. Code conventions

- User-facing text belongs in `values/strings.xml` and `values-it/strings.xml`; keep both locales in sync.
- **Category IDs and placeholder merchant names are Italian on purpose** (`Spesa`, `Ristoranti`, `Trasporti`, `Casa`, `Salute`, `Svago`, `Shopping`, `Altro`; `SCONOSCIUTO`, `CONTANTI`, `CARTA`). They are stored in users' databases and in learned rules, so renaming them needs a database migration. Use `OfflineCategories.label(id)` and `OfflineCategories.merchantLabel(name)` whenever you display them.
- The SMS parser and the merchant dictionary are written for Italian-language SMS and Italian merchants. Support for other countries is welcome as separate, well-tested additions.

## 5. Pull requests

- One change at a time, with a short description of what changes and why.
- If the database schema changes, a **Room migration** that preserves existing data is required, and `tools/migration_check.py` must be updated.
- No third-party services, tracking libraries or network calls. Spese is fully offline and must not declare the `INTERNET` permission.
- Update `CHANGELOG.md` if the change is visible to users.

## License of contributions

By submitting a pull request you agree that your contribution is distributed under the same license as the project, **GNU GPL v3.0**.
