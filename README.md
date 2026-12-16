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
  am stop-service -n com.google.android.projection.gearhead/com.google.android.projection.gearhead.companion.DeveloperHeadUnitNetworkService || am force-stop com.google.android.projection.gearhead
  ```

The tile state only flips when the shell command exits with code `0`; failures preserve the previous state and record full stdout/stderr and duration in the **Logs** tab.

### Automatic USB Car Connect / Disconnect

The **Android Auto Head Unit** macro also has **Auto-toggle on USB Car Connect** enabled by default:
- Plugging into a car USB port automatically runs the ON command (`USB_CAR_CONNECTED`) and activates the Quick Settings tile.
- Unplugging automatically runs the OFF command (`USB_CAR_DISCONNECTED`) and deactivates the tile.
- Wall AC/wireless chargers are ignored unless **Also trigger on wall chargers** is enabled.

## Features

- **Trigger → Action → Constraint Engine**: Supports Quick Settings Tile toggles (2 dedicated tile slots), USB Car Connect/Disconnect, Manual runs, Battery level thresholds, Charger connected/disconnected, and Boot completed triggers, with Battery %, Charging state, Screen state, and Shizuku readiness constraints.
- **Shizuku & Root Shell Execution**: Uses Shizuku's modern `UserService` (`IShellUserService` AIDL + `Shizuku.bindUserService`) with a 30s command timeout, plus Root (`su`) and Auto fallback modes.
- **Material 3 Compose UI**: Home dashboard (Shizuku status + quick ON/OFF controls + USB Car auto-toggle + one-tap tile add), Macros list & visual editor, Quick Settings Tile slot manager, and Execution Logs viewer.
- **Background Trigger Service**: `specialUse` foreground service monitoring USB car connection, battery, and charger triggers, plus boot recovery.

## Setup on Your Device

1. Download the latest `app-debug.apk` from [GitHub Releases](https://github.com/lilkid2/MacroFlow/releases) (or build locally) and install it on your Android device (`Android 8.0+` / API 26+).
2. Open **Shizuku** and start the service (via Wireless Debugging or ADB).
3. Open **MacroFlow** and tap **Grant Shizuku Permission**.
4. Tap **Add Quick Settings Tile** on the Home screen (or edit Quick Settings on Android 12 and below to drag **AA Head Unit** into active tiles).
5. Turn on **Auto-toggle on USB Car Connect** / **Start Monitor** on the Home screen for automatic car plug/unplug toggling, or tap the **AA Head Unit** tile manually. Inspect command output in the **Logs** tab.

## Build & Test Locally

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at:
`app/build/outputs/apk/debug/app-debug.apk`
