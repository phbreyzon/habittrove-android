# HabitTrove Android

Local-first Android app inspired by [HabitTrove](https://github.com/dohsimpson/HabitTrove) (`phbreyzon/habittrove` image), built with Kotlin + Jetpack Compose + Material 3.

## Screenshots

| Habits | Rewards | Coins | Settings |
|---|---|---|---|
| <img src="docs/screenshots/habits.png" width="220" /> | <img src="docs/screenshots/rewards.png" width="220" /> | <img src="docs/screenshots/coins.png" width="220" /> | <img src="docs/screenshots/settings.png" width="220" /> |

## Features

- **Local-first data** (no server required): habits/tasks, rewards, coin balance + transaction history, persisted as JSON in app storage.
- **HabitTrove-like flows**: complete habits/tasks to earn coins, undo today's completion, redeem rewards (with per-reward daily limits), manual coin adjustments.
- **Custom coins**: create up to 5 custom coins (emoji + name) and use them as optional rewards/costs on habits and rewards.
- **Material 3 UI**: dynamic color (Material You), expressive surfaces, adaptive light/dark theme.
- **Settings**: theme mode, dynamic color toggle, custom coin management, server URL field reserved for future sync.

## Project layout

```text
app/src/main/java/dev/mrf/habittrove/
  data/model/      # Habit/Reward/Transaction/AppState models
  data/local/      # JSON file persistence (local-first)
  ui/theme/        # Material 3 theme
  ui/screens/      # habits, rewards, coins, settings
  ui/components/   # shared UI components
  ui/              # ViewModel
```

## Build locally (NixOS / Nix)

This repo includes a `flake.nix` dev shell with JDK 17, Gradle, and the Android SDK:

```bash
nix develop
./gradlew assembleRelease
```

APK output: `app/build/outputs/apk/release/app-release.apk`.

## Build locally (standard Android toolchain)

Requirements: JDK 17 + Android SDK (platform 35, build-tools 35.0.0).

```bash
./gradlew assembleRelease
```

## CI

GitHub Actions workflow: `.github/workflows/android.yml`

- triggers on push/PR/manual dispatch
- builds `assembleDebug` and runs `testDebugUnitTest`
- uploads the debug APK as a workflow artifact

## Notes

- New installs start empty (no seed data).
- Release builds are currently signed with the debug keystore for easy sideloading; use a proper release keystore before distributing widely.
- Sync with a HabitTrove backend is planned.
