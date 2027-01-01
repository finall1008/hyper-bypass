# HyperBypass

English | [简体中文](README.md)

Automatic hardware bypass charging and HyperIsland / rear-display status tool
for **Xiaomi HyperOS 4 (Android 17 / Surge MCA) rooted devices**.

When the device is connected to external power and a selected target app (such
as a heavy game) is launched, HyperBypass cuts the battery charge/discharge path
through Xiaomi's Surge MCA charge voting interface and powers the mainboard
directly from the external supply. At the same time it uses Android 16/17's
native `Promoted Ongoing` notification to show live current, temperature, input
voltage and battery level on the main-screen HyperIsland and the rear display.

---

## Highlights

- **True hardware bypass (Surge MCA Voter)**
  - An independent voter client, `hyper_bypass`, writes to
    `/sys/class/xm_power/charger/charge_interface/charge_enable` (wired `quick` /
    `buck`, optionally wireless `wl_quick` / `wl_buck`), keeping net battery
    current around `0 mA` without interfering with stock thermal or safety votes.
- **Custom package triggers**
  - Only while **plugged in and screen on**, a single persistent root shell
    parses the main display's `topResumedActivity` (automatically ignoring the
    rear display `com.xiaomi.subscreencenter`), with no accessibility service
    overhead.
  - Supports app search & selection, a minimum battery protection (default
    `20%`), a switch-out debounce delay, and quick mode switching (Auto / Force
    bypass / Paused).
- **HyperIsland + rear-display status**
  - Declares `POST_PROMOTED_NOTIFICATIONS` and uses
    `setRequestPromotedOngoing(true)`. While active, the pill shows a compact
    status (e.g. `Byp 36°`), and the expanded / rear view shows three compact
    lines (`Bypass · app name` / `0 mA · temperature` / `USB voltage · battery%`),
    with a one-tap "Resume charging" action.
  - Standby notification ID (`41001`) and island notification ID (`41002`) are
    kept separate; the island is removed immediately when leaving the target app
    or unplugging, with no leftovers.
- **Four-state fallback to normal charging**
  - Unplug broadcast, service exit, shutdown broadcast and boot self-check all
    force-write the normal charging vote.
- **Quick Settings tile**
  - A QS tile cycles through Auto / Force bypass / Paused.

---

## Requirements & setup

1. **System**: a Xiaomi device with the Surge MCA power framework exposing
   `/sys/class/xm_power/charger/charge_interface/charge_enable` (verified on
   Xiaomi 18 Pro / HyperOS 4 / Android 17), with root (e.g. SukiSU / KernelSU /
   Magisk).
2. **First-time setup**:
   - Install the APK, open the app and allow `HyperBypass` superuser access in
     your root manager;
   - Grant the system notification permission, and enable "live updates /
     HyperIsland" and unrestricted battery usage in system settings;
   - Search the list and tick the apps you want bypass charging for.

---

## Local build & CI release

### Local debug build
```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### GitHub Actions release signing
Push a `v*` tag (matching `versionName` in `app/build.gradle.kts`) or manually
trigger the `Release` workflow in Actions. CI verifies the signing certificate
fingerprint and publishes `HyperBypass-v<version>.apk` with a `.sha256` checksum
file.

The repository needs these 4 Secrets:
- `RELEASE_JKS_BASE64`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

---

## Localization

UI text is localized through Android string resources: Chinese is the default
resource set and English is provided in `values-en`. The app follows the system
language automatically.

## License

[MITNC-1.0](LICENSE)
