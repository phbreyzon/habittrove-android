# HabitTrove Android

Local-first Android prototype for [HabitTrove](https://github.com/dohsimpson/HabitTrove) (`phbreyzon/habittrove` image), built with Kotlin + Jetpack Compose + Material 3.

## What this prototype includes

- **Local-first data** (no server required): habits/tasks, wishlist rewards, coin balance + transaction history, persisted as JSON in app storage.
- **HabitTrove-like flows**: complete habits to earn coins, undo today's completion, redeem wishlist rewards, manual coin adjustments.
- **Material 3 / expressive UI**: dynamic color (Material You), large rounded surfaces, expressive top bars, modern navigation.
- **Settings**: theme mode, dynamic color toggle, server URL field reserved for future sync.

## Project layout

```text
app/src/main/java/dev/mrf/habittrove/
  data/model/      # Habit/Wishlist/Transaction/AppState models
  data/local/      # JSON file persistence (local-first)
  ui/theme/        # Material 3 theme
  ui/screens/      # habits, wishlist, coins, settings
  ui/              # ViewModel
```

## Build locally (NixOS / Nix)

This repo includes a `flake.nix` dev shell with JDK 17, Gradle, and the Android SDK:

```bash
nix develop
./gradlew assembleDebug
```

The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

## Build locally (standard Android toolchain)

Requirements: JDK 17 + Android SDK (platform 35, build-tools 35.0.0).

```bash
./gradlew assembleDebug
```

## CI

GitHub Actions workflow: `.github/workflows/android.yml`

- triggers on push/PR/manual dispatch
- builds `assembleDebug` and runs `testDebugUnitTest`
- uploads the debug APK as a workflow artifact

## Next steps (planned)

- Real sync with a HabitTrove backend API (server URL already configurable)
- Auth/session against HabitTrove
- Calendar heatmap, habit frequency/rrule editor, drawings, notifications
- Signed release build
