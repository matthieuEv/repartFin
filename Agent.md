# Agent Notes

This file provides minimal context for agents working on this repository.

## Project

`repartFin` is an Android Kotlin/Jetpack Compose app that helps prepare a monthly investment allocation.

The app lets users configure financial products, define a target allocation, enter a monthly DCA amount, calculate proposed purchases, validate a month, and import/export CSV data.

## Stack

- Native Android
- Kotlin
- Jetpack Compose
- Room
- Gradle Kotlin DSL

## Useful Commands

From the repository root:

```bash
./gradlew testDebugUnitTest
```

This command compiles the debug code and runs the unit tests.

## Main Structure

- `app/src/main/java/com/timat/repartfin/ui/month/`: "Ce mois" tab (proposal, validation sheet).
- `app/src/main/java/com/timat/repartfin/ui/portfolio/`: "Portefeuille" tab (lines, editor, CSV sync).
- `app/src/main/java/com/timat/repartfin/ui/history/`: "Historique" tab.
- `app/src/main/java/com/timat/repartfin/ui/settings/`: safety margin and CSV export.
- `app/schemas/`: exported Room schemas. Every schema change needs a new migration in `AppContainer` and a
  case in `app/src/androidTest/.../MigrationTest.kt`. Never use `fallbackToDestructiveMigration` or
  `OnConflictStrategy.REPLACE` on `financial_products` (it cascades and deletes purchase history).
- `app/src/main/java/com/timat/repartfin/ui/auth/`: biometric lock. `MainActivity` is a `FragmentActivity`:
  keep the explicit `androidx.fragment` dependency (biometric alone pulls 1.2.5, which crashes every
  Compose `rememberLauncherForActivityResult` with "Can only use lower 16 bits for requestCode").
- `app/src/main/java/com/timat/repartfin/domain/`: models and calculation logic.
- `app/src/main/java/com/timat/repartfin/data/`: repository, CSV handling, prices, and persistence.
- `app/src/main/AndroidManifest.xml`: Android configuration, main activity, and orientation.

## Change Guidelines

- Follow the existing Kotlin style.
- Keep changes focused on the request.
- Do not modify data, exports, or generated files without a clear reason.
- Run `./gradlew testDebugUnitTest` after changing Kotlin code or the manifest.
- Preserve local data storage and avoid adding unnecessary network dependencies.

## Notes

- The main activity is locked to portrait orientation.
- App access is protected by biometric authentication.
- Money values are handled in cents in domain logic.
- Target allocations are represented in basis points, with `10_000` meaning `100%`.
- This repository is intended to be public: do not add secrets, API keys, personal data, or real portfolio information.
