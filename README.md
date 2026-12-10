# WrenchMask

A DIY LED mask controller with a Bluetooth button remote and an optional EMG smile trigger.

WrenchMask is a personal cosplay project inspired by Wrench's expressive mask from *Watch Dogs 2*. It combines an Android app, programmable LED glasses, and two independent Seeed Studio XIAO ESP32-C3 boards: one for a handheld remote and one for a MyoWare muscle sensor.

The phone acts as the bridge between the controllers and the glasses. The ESP32 boards do not control the glasses directly.

```text
Six-button remote / XIAO ESP32-C3 ── BLE ──┐
                                        ├── Android app ── BLE ── LED glasses
MyoWare sensor / XIAO ESP32-C3 ──── BLE ──┘
```

## Features

- 21 built-in pixel expressions, including crosses, surprise, anger, sadness, questions, a smirk, and `<3` symbols.
- Four editable custom-expression slots.
- A six-button Bluetooth remote with configurable button assignments.
- Optional smile control: smiling displays happy eyes; relaxing returns to crosses.
- A remote button to enable or disable EMG control.
- Manual expression selection disables EMG control so it does not immediately override the selected expression.
- Optional subtle changes to pixels along expression contours.
- USB power for both controllers, including power-bank operation.

## Hardware

| Component | Purpose |
| --- | --- |
| Compatible BLE LED glasses with a 36 × 12 pixel panel | Expression display |
| Android phone with Bluetooth Low Energy | Runs the controller app |
| XIAO ESP32-C3 with external antenna | Button remote |
| Six normally open momentary pushbuttons | Manual controls |
| A second XIAO ESP32-C3 with external antenna | EMG controller |
| MyoWare 2.0 Muscle Sensor | Measures muscle activity |
| MyoWare Cable Shield, compatible electrode cable, and adhesive electrodes | Remote electrode placement |
| USB cables and power banks | Controller power |
| Insulated wire and a nonconductive enclosure | Assembly |

The glasses tested during development were advertised as `GLASS-09EEC0` and used the Shining Glasses protocol. Similar-looking glasses may use different firmware or protocols; compatibility is not guaranteed.

## Repository layout

```text
android/                     Android Java sources, resources, manifest, and build script
firmware/WrenchRemoteBLE4/    Six-button BLE remote for Arduino-ESP32 4.x
firmware/MyoWareSmileBLE4/    EMG smile detector with BLE for Arduino-ESP32 4.x
docs/                        Wiring and electrode-placement illustrations
tests/                       Host-side protocol and remote-counter checks
tools/                       Diagram-generation and test scripts
```

## Remote wiring and default assignments

Each button connects one input pin to a shared `GND`. The firmware enables `INPUT_PULLUP`; no external pull-up resistors are required. Button contacts must not connect to `3V3` or `5V`.

| Button | XIAO pin | GPIO | Default action |
| --- | --- | --- | --- |
| K1 | D1 | 3 | Surprise |
| K2 | D2 | 4 | Anger |
| K3 | D3 | 5 | Question marks |
| K4 | D4 | 6 | Toggle EMG control |
| K5 | D5 | 7 | Smirk |
| K6 | D6 | 21 | Sadness |

Assignments can be changed in the app. K1–K6 identify electrical inputs; label the physical buttons to match your wiring.

![Six-button wiring](docs/remote-six-usb-wiring.png)

Power the remote through its USB-C connector. The current assembly does not use a directly wired battery or the `BAT` pads.

## EMG wiring

| MyoWare output | XIAO ESP32-C3 connection |
| --- | --- |
| VIN | 3V3 |
| GND | GND |
| ENV | D1 / A1 / GPIO3 |

The EMG controller is a separate board from the remote. Its firmware reads the envelope signal, smooths it, and applies separate activation and release thresholds with a minimum hold time.

The current settings are activation above `800` for `150 ms` and release below `600` for `300 ms`, using a 12-bit ADC. These values were calibrated for one electrode placement and must be adjusted for other users or placements. The sensor measures muscle activity; it does not identify a person's feelings. One channel is currently used as a smile trigger.

The diagrams in `docs/` are placement guides, not a substitute for checking the actual board labels and wiring.

## Upload the firmware

1. Install Arduino IDE and the **esp32 by Espressif Systems** board package, version **4.x** for the BLE sketches in this repository.
2. Select **XIAO_ESP32C3** and the board's serial port.
3. Upload `firmware/WrenchRemoteBLE4/WrenchRemoteBLE4.ino` to the remote board. Serial Monitor at **115200 baud** reports button presses.
4. Upload `firmware/MyoWareSmileBLE4/MyoWareSmileBLE4.ino` to the separate EMG board if using EMG.
5. Attach each board's external antenna before Bluetooth operation, with power disconnected while attaching it.

Both included sketches use the Arduino-ESP32 4.x `<BLE.h>` API. Older firmware versions and standalone test sketches are intentionally excluded from this repository snapshot.

## Build the Android app

The app uses a lightweight PowerShell build script rather than Gradle. Opening this folder in Android Studio does not provide a ready-made Gradle project.

Requirements:

- Windows with PowerShell.
- JDK 21, as used for the packaged build verification.
- Android SDK Build Tools 36.0.0.
- Android SDK Platform 36.

Set the paths for your machine and run from the repository root:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_SDK_ROOT = 'C:\path\to\Android\Sdk'
& .\android\build.ps1
```

The APK is written to `artifacts/WrenchMask-0.5.1.apk`. The script creates an ignored local development signing key on the first build. Its default password is for local development only.

The original signing key is not included. An APK signed with a newly generated key cannot update an existing installation signed with the original key. Use your existing key through the build script's `-KeyStore`, `-StorePass`, and `-KeyAlias` parameters, or back up custom drawings before uninstalling the old app. Uninstalling removes app data.

## Use the system

1. Close Shining Glasses and other apps connected to the glasses.
2. Open WrenchMask and connect the glasses, granting the requested Bluetooth permissions.
3. Power the remote and select **Подключить пульт** (“Connect remote”). It advertises as `Wrench-Remote`.
4. For smile control, power the EMG board and select **Подключить EMG** (“Connect EMG”). It advertises as `Wrench-EMG`.
5. Use K4 to enable or disable EMG control. Other expression buttons return control to the remote.

The current interface is in Russian. Keep the app open and the phone screen on for the most predictable remote operation. Background operation is not guaranteed.

## Known limitations and verification

- Custom expressions are transmitted as pixel updates. Instant atomic switching and game-like blinking have not been achieved on the tested glasses.
- Faster transmission can cause missing pixels on some connections. The app includes a slower mode and a restore-image action.
- Some experimental glasses-memory commands remain in the sources; their behavior is not established and they are not part of the normal remote workflow.
- The six-button serial wiring test was reported working on the assembled remote. End-to-end operation of the latest BLE remote build still needs hardware verification.
- Host-side checks cover recovery-frame reconstruction and remote counter handling. They do not replace testing on the glasses, phone, and controllers.

Run the included host-side checks with:

```powershell
& .\tools\test.ps1 -Jdk 'C:\path\to\jdk-21'
```

## Electrical safety

Disconnect power before soldering. Insulate exposed joints and secure cables so movement does not pull on solder pads.

When electrodes are attached to a person, use battery-only power. Do not charge the power bank from mains while it powers the body-connected EMG system. Do not connect that system to an ordinary mains-connected computer. Disconnect electrodes from skin before programming. Follow the [MyoWare safety instructions](https://learn.sparkfun.com/tutorials/getting-started-with-the-myoware-20-muscle-sensor-ecosystem/all).

## References

- [Seeed Studio XIAO ESP32-C3 documentation](https://wiki.seeedstudio.com/XIAO_ESP32C3_Getting_Started/)
- [MyoWare 2.0 setup guide](https://learn.sparkfun.com/tutorials/getting-started-with-the-myoware-20-muscle-sensor-ecosystem/all)
- [Arduino-ESP32](https://github.com/espressif/arduino-esp32)

This is an independent fan project and is not affiliated with Ubisoft, Seeed Studio, SparkFun, or the glasses manufacturer.
