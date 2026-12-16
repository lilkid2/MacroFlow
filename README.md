# MacroFlow

MacroFlow is a MacroDroid-style Android automation app built with Kotlin, Jetpack Compose (Material 3), Room, Quick Settings Tiles, a Foreground Trigger Service, Execution Logs, and privileged shell execution via **Shizuku** (`UserService`) with optional Root (`su`) fallback.

## Pre-Configured Android Auto Head Unit Tile

Out of the box, MacroFlow seeds an **Android Auto Head Unit** macro bound to **Quick Settings Tile Slot 1 (`AA Head Unit`)**:

- **Tile Turned ON (`SHIZUKU_SHELL`)**:
  ```sh
  am start-foreground-service -W com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService
  ```
- **Tile Turned OFF (`SHIZUKU_SHELL`)**:
  ```sh
  am stop-service com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService
  ```

The tile state only flips when the shell command exits with code `0`; failures preserve the previous state and record full stdout/stderr and duration in the **Logs** tab.

## Features

- **Trigger → Action → Constraint Engine**: Supports Quick Settings Tile toggles (2 dedicated tile slots), Manual runs, Battery level thresholds, Charger connected/disconnected, and Boot completed triggers, with Battery %, Charging state, Screen state, and Shizuku readiness constraints.
- **Shizuku & Root Shell Execution**: Uses Shizuku's modern `UserService` (`IShellUserService` AIDL + `Shizuku.bindUserService`) with a 30s command timeout, plus Root (`su`) and Auto fallback modes.
- **Material 3 Compose UI**: Home dashboard (Shizuku status + quick ON/OFF controls + one-tap tile add), Macros list & visual editor, Quick Settings Tile slot manager, and Execution Logs viewer.
- **Background Trigger Service**: Optional `specialUse` foreground service for battery and charger triggers, plus boot recovery.

## Setup on Your Device

1. Download the debug APK from the **GitHub Actions** `MacroFlow-debug-apk` artifact (or build locally) and install it on your Android device (`Android 8.0+` / API 26+).
2. Open **Shizuku** and start the service (via Wireless Debugging or ADB).
3. Open **MacroFlow** and tap **Grant Shizuku Permission**.
4. Tap **Add Quick Settings Tile** on the Home screen (or edit Quick Settings on Android 12 and below to drag **AA Head Unit** into active tiles).
5. Tap the **AA Head Unit** tile to start/stop `DeveloperHeadUnitNetworkService`, and inspect command output in the **Logs** tab.

## Build & Test Locally

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at:
`app/build/outputs/apk/debug/app-debug.apk`
