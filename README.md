# Quest Camera Relay

Relay up to three camera feeds from a Quest headset to a PC over Wi-Fi. Each camera has its own MJPEG stream and optional on-headset preview. USB MJPEG, JPEG serial and ESP32 MJPEG sources preserve the original JPEG payload. Preview decoding is separate. Slow viewers can skip frames. Android Camera supplies raw pixels and requires JPEG encoding, so choose the USB device directly on Quest for passthrough.

**Use a trusted network.** The HTTP endpoints have no authentication or encryption. Anyone who can reach the ports can view the feeds. Do not expose them to the internet.

## Quest demo

The video shows all three feeds running in root hotspot mode, then shows the standard hotspot and Wi-Fi Direct options.

[![Quest Camera Relay demo preview](docs/quest-hotspot-demo.png)](https://github.com/kershvrc/QuestCameraRelay/releases/download/v0.6/quest-hotspot-demo.webm)

[Download the WebM demo](https://github.com/kershvrc/QuestCameraRelay/releases/download/v0.6/quest-hotspot-demo.webm).

## Camera hotspot

Open **Configure** to choose a mode. Start the hotspot, connect the cameras to it, then start the relay.

| Mode | Credentials | Root |
| --- | --- | --- |
| Standard | Android assigns the name and password | No |
| Wi-Fi Direct | Your password and a name beginning with DIRECT-xy | No |
| Root | Your SSID and WPA2 password | Yes |

Root mode requests 2.4 GHz and applies a DHCP compatibility route on the Quest firmware tested. The relay can discover .local camera addresses on that hotspot. The PC should use the Quest's home Wi-Fi address to access the output streams. Grant superuser access only if you choose root mode.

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

## Build your own APK

For a ready-to-install APK, download the [latest release](https://github.com/kershvrc/QuestCameraRelay/releases/latest).

1. Clone the repository and open the folder containing `settings.gradle` in Android Studio.
2. In SDK Manager, install Android SDK Platform 34 and Android SDK Build Tools 34.0.0. Select JDK 21 as the Gradle JDK and let the project sync.
3. Open a terminal in the project folder. Use JDK 21 for the terminal as well. Run the command for your system.

| System | Command |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat :app:assembleDebug` |
| macOS or Linux | `./gradlew :app:assembleDebug` |

Sideload `app/build/outputs/apk/debug/app-debug.apk` onto your headset. This build installs alongside the official release and uses separate settings.

## Third-party code

The serial drivers under app/src/main/java/com are from [usb-serial-for-android v3.9.0](https://github.com/mik3y/usb-serial-for-android/tree/v3.9.0), with the AndroidX IntDef annotation removed for the standalone build. See [the bundled MIT notice](app/src/main/assets/USB-LICENSE.txt).
