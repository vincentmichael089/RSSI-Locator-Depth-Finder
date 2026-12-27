# RSSI Locator and Depth Finder

An Android app that estimates where a Bluetooth device is, including **how deep** it is below the ground.
The idea: help find people buried under rubble, who are likely close to their phone, watch or earbuds.
It works fully offline.

> **Status: proof of concept.** Not tested in the field yet and not a certified rescue tool.
> "No signal does not mean no person."

## How it works

1. Walk to three points (P1, P2, P3), about 15 m apart, and press **Record** at each one.
2. At each point the app records Bluetooth signal strength (RSSI) for every device in range and a GPS fix.
3. The three points form the base of a tetrahedron and the device is its apex. The six edges are:
   - the three sides of the triangle, from GPS (projected into local east/north meters around P1, so the
     hemisphere, the equator and the antimeridian don't matter), and
   - the three distances to the device, from RSSI with the log-distance model
     `d = 10^((txPower - RSSI) / (10 n))`.
4. Depth is the tetrahedron's height: `h = 3V / A`, where the volume comes from the six edges
   (Cayley-Menger) and the base area from Heron's formula. When noise makes the edges inconsistent, the app
   falls back to a least-squares best fit and shows a ± range.
5. The map shows the triangle and each device as a dot labelled with its depth only. Blue dots are your own
   paired devices, orange dots are unknown ones.

The formula cannot tell above from below the ground, so the app assumes below.

## Accuracy

In simulation (GPS error about 3 m, Bluetooth noise about 2 dB), depth is typically off by about 1.5 to 1.8 m
and the position on the map by about 3 m. GPS is the main limit. See [docs/triangle-size.md](docs/triangle-size.md).

## Privacy and permissions

- Only Bluetooth scanning, precise location (foreground only) and internet (map tiles only).
  "Show my devices" asks for Bluetooth connect permission, and only if you turn it on.
- Never connects or pairs. No device names or addresses are shown, stored or logged.
- No accounts, analytics, crash reporting or cloud. Readings stay in memory and are never saved to storage.
- No Google Play Services: location comes from the phone's GPS.
- Offline mode blocks all network access. Map tiles you have viewed are cached, and outside them a meter grid
  is shown.

## Build

Requirements: JDK 17 and the Android SDK (platform 35). Point Gradle at the SDK with `sdk.dir` in
`local.properties` or with `ANDROID_HOME`.

```sh
./gradlew assembleDebug                  # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest              # domain and ViewModel tests on the JVM
./gradlew validateDebugScreenshotTest    # screenshot tests (phones, landscape, foldable, tablet, font 200%)
```

Minimum Android 6.0 (API 23), target API 35.

The **debug** build has a demo mode with simulated devices and GPS, so you can try the app without walking
around. Release builds don't include it.

## Project layout

- `app/src/main/kotlin/.../domain`: the math (tetrahedron, projection, RSSI model, best fit), with no Android imports.
- `app/src/main/kotlin/.../platform`: Bluetooth, GPS and compass behind interfaces.
- `app/src/main/kotlin/.../ui`: Jetpack Compose screens and the ViewModel (MVVM).
- `app/src/debug`: the demo mode.
- `research/`: the original RSSI measurement sheet.
- `CLAUDE.md`: the full design rules and decisions.
