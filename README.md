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
- **Shared space**: switch between a private local space and a shared space with the stacked-arrow FAB. Shared habits/tasks/rewards are stored separately in `habittrove-shared.json` and synchronised over MQTT.
- **Pairing**: the main device creates a shared space and shows an 8-character code. The agent enters the code, keeps its local space, and replaces its shared space with the main's snapshot.
- **One wallet per device**: local and shared actions both use the same coin balance; shared actions are labelled in transaction history.
- **Live shared actions**: creating/editing/deleting shared items works offline, but completing or redeeming requires the partner to be online.
- **Main-owned currency**: the main's custom coin definitions replace the agent's on pairing. The agent's coin settings stay locked until it unpairs.
- **Material 3 UI**: dynamic color (Material You), expressive surfaces, adaptive light/dark theme.
- **Settings**: theme mode, dynamic color toggle, local app blocking, MQTT connection, shared-space pairing, and custom coin management.

## Shared space over MQTT

HabitTrove uses [Eclipse Paho](https://www.eclipse.org/paho/) MQTT v3.1.1 over WebSocket. Mosquitto is a good broker; it can sit behind Pangolin/Traefik with TLS terminated at the proxy.

### Set up the broker

1. Enable Mosquitto's WebSocket listener. It can be plain WebSocket inside the LAN when Pangolin terminates TLS.
2. Require authentication (`allow_anonymous false`) and point Mosquitto at a password file.
3. Expose the WebSocket listener through Pangolin, for example at `wss://mqtt.example.com/mqtt`.
4. Configure Pangolin so `/mqtt` bypasses SSO. Mosquitto must remain the authentication boundary because MQTT clients do not carry Pangolin sessions.
5. Give each phone its own Mosquitto username/password. Both users need read/write access to the shared-space topics.

Example Mosquitto ACL for one shared space:

```text
user phone-main
topic readwrite ht/SPACE123/#

user phone-agent
topic readwrite ht/SPACE123/#
```

For stricter isolation, use a different space ID per pair and scope each user to that space. Do not leave `topic #` open to every authenticated user if the broker is shared with other services.

### Pair the phones

1. On both phones, open **Settings → Sync connection** and enter the same MQTT WebSocket URL and each phone's username/password. Tap **Save**.
2. On the main phone, tap **Create shared space**. It displays an 8-character pairing code.
3. On the agent phone, tap **Join shared space** and enter the code.
4. The main's shared habits/tasks/rewards and custom coins replace the agent's shared space. The agent's local space is untouched.
5. Keep both apps open while completing or redeeming shared items. Metadata edits made while the partner is offline are merged when the connection returns.

### Topic and message layout

| Purpose | Topic | Retained | QoS |
|---|---|---|---|
| Device snapshot | `ht/<spaceId>/state/<deviceId>` | yes | 1 |
| Presence | `ht/<spaceId>/presence/<deviceId>` | yes | 1 |

- Each device publishes its own full snapshot and subscribes to `ht/<spaceId>/state/+` and `ht/<spaceId>/presence/+`.
- Presence uses a retained last-will message so a crashed phone becomes offline automatically.
- Snapshots contain habits, rewards, custom coin definitions, and device identity. Wallets and transactions stay device-local.
- Completion/redemption events are unioned by event ID. Metadata uses a separate last-writer-wins clock, and deletions win.
- Shared rewards can never block apps; app blocking is local-only.

## Project layout

```text
app/src/main/java/dev/mrf/habittrove/
  data/model/      # Habit/Reward/Transaction/AppState/SharedState models
  data/local/      # JSON file persistence (local-first + shared snapshot)
  data/sync/       # MQTT transport, presence, snapshot merge protocol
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
- MQTT sync runs while the app process is alive. Android may stop background sync when the OS reclaims the process; the app reconnects and republishes when reopened.
- MQTT credentials are stored in the app's private `habittrove-state.json`. Keep the phone's app sandbox and broker credentials protected.
- Paho reports some WebSocket authentication failures as `IOException: Already connected`; the app maps that to an authentication error in **Settings → Sync connection**.
