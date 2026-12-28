# Quest Camera Relay

Relay up to three camera feeds from a Quest headset to a PC over Wi-Fi. Each camera has its own MJPEG stream and optional on-headset preview. The relay forwards JPEG data without re-encoding it.

**Use a trusted network.** The HTTP endpoints have no authentication or encryption. Anyone who can reach the ports can view the feeds. Do not expose them to the internet.

## Use

1. Sideload the APK and open Quest Camera Relay. Connect the cameras through a USB OTG adapter or hub. Select Rescan after connecting devices.
2. Assign a source to each channel. Auto selects bulk USB video when available or defaults to serial at 3,000,000 baud. Pick a baud rate to force serial mode. For ESP32 network cameras, paste the actual MJPEG URL.
3. Select Start and allow the requested USB permissions. Toggle Preview on any active channel to check framing. Previews start off, run locally at a reduced refresh rate and pause when hidden.
4. Open a stream in a PC browser or an application that accepts MJPEG URLs. If multicast DNS is unavailable, substitute the headset IP shown in the app. Append /jpg for a snapshot.
5. Select Stop before changing sources or disconnecting cameras. Turning off a preview alone leaves the stream running.

| Channel | Stream |
| --- | --- |
| Left eye | http://questcam.local:8081 |
| Right eye | http://questcam.local:8082 |
| Mouth | http://questcam.local:8083 |

## Compatibility

Targets Quest 3 and OpenIris-style devices. The USB video reader expects bulk MJPEG, including the two-byte packet headers on the ESP32 303a:8000. Isochronous cameras, raw video and serial protocols requiring a startup command are unsupported. USB device addresses may change after reconnecting. Check the assignments again after a rescan. Only run one questcam.local responder on a network.

## Build on Windows

Use PowerShell 7, Android Studio with its bundled JDK 21, Android SDK Platform 34 and SDK Build Tools 36.1.0. The script assumes the standard Windows installation paths. Adjust the paths in src/build.ps1 if needed.

Run **./src/build.ps1** from the repository root. The script compiles, signs and verifies **build/QuestRelay.apk**. It generates a local development key on first build. Keep that key private and retain it for subsequent updates. A different signing key requires uninstalling the old app first, which removes its settings.

## Third-party code

The serial drivers under src/com are from [usb-serial-for-android v3.9.0](https://github.com/mik3y/usb-serial-for-android/tree/v3.9.0), with the AndroidX IntDef annotation removed for the standalone build. See [the bundled MIT notice](src/USB-LICENSE.txt).
