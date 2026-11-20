# Android RSSI Distance Estimator

Android app that pinpoints a Bluetooth device in 3D, mainly to help find people buried under rubble
(assumed close to their phone, watch or earbuds). Must work fully offline.

The user walks to 3 points (P1, P2, P3) and presses a button at each. Each press records Bluetooth RSSI
for every device in range and a GPS fix. The 3 points form the triangle base, the device is the apex of a
tetrahedron. Depth = `h = 3V / baseArea` (volume from six edges, base area by Heron).

Status: execution started 2026-11-16. Work milestone by milestone; stop and report after each milestone.

## Language and stack
- Kotlin only. Migrate the existing Java files to Kotlin one at a time, in separate commits from behaviour changes.
- Modernise the build: AGP 8.x with matching Gradle wrapper, `google()` + `mavenCentral()` (no jcenter),
  AndroidX instead of Support Library, compileSdk/targetSdk current, minSdk 23.
- UI: Jetpack Compose. Map: osmdroid.
- No Google Play Services. Location from platform `LocationManager` (GPS_PROVIDER), not Fused.

## Architecture
- MVVM + unidirectional data flow. UI observes `StateFlow<UiState>`, sends events to the ViewModel.
- Pure math in a `domain` package with no Android imports, unit-tested on the JVM:
  - `Tetrahedron`: volume from six edges (Cayley-Menger), base area (Heron), height, horizontal offsets.
  - `LocalProjection`: lat/lon to local east/north meters relative to P1.
  - `RssiDistanceModel`: RSSI (dBm) to meters.
  - `ReadingAggregator`: averages several RSSI and GPS samples per point.
- Android edges behind interfaces (`LocationSource`, `BluetoothScanner`, `PairedDevices`, `Compass`, `TileSource`)
  so they can be faked in tests.
- SOLID, immutable data classes, no logic in Activities, constructor injection (manual or Hilt).
- Noisy readings: the exact tetrahedron result is used when the six edges are consistent. When they are
  nearly consistent (noise), fall back to a least-squares best-fit 3D position and report depth with a
  confidence range (e.g. "3.2 m ± 0.8"). Fail only when readings are clearly impossible. The fallback is
  explicit in the result type, never a silent `abs()`. If the fit ends pinned at the surface limit (z = 0)
  the quality is `SurfaceLimited` and the UI shows "Depth uncertain, could be deeper", never "0 m".
- Return explicit results (sealed class), never hide bad geometry with `abs()`. Cases to surface:
  triangle inequality violated, `hy² < h²`, collinear points, NaN input, device missing at a point.

## RSSI to distance
- RSSI is in dBm, negative, closer to 0 = stronger (about -30 very close, -100 edge of range).
- Old bug: `a * Math.pow(RSSI, b)` with negative RSSI returns NaN in Java. Also `MainActivity` passed readings
  in order 1, 0, 2. Both are to be fixed, not ported.
- Use the log-distance model `d = 10^((txPower - RSSI) / (10 * n))`. Calibration: txPower = RSSI measured at 1 m,
  n about 2 outdoors, 2.5 to 3 indoors/rubble. Calibration values configurable in settings.
- RSSI is noisy (±2 to 5 m). Capture several samples per point (a few seconds) and use the median or mean.

## Bluetooth scanning
- Scan Classic discovery and BLE at the same time, merge into one device list.
- Read only address, RSSI and type flags from results. Ignore the rest of the advertisement payload. Never connect or pair.
- BLE devices use rotating random addresses (often about 15 min). The address is used only internally to match
  the same device across P1 to P3 and average its readings. It is never displayed.
- If a device seen at P1 is missing later, warn ("device lost, redo capture"). Do not try to guess matches.
- Paired ("known") devices: opt-in toggle "Show my devices". Only then request `BLUETOOTH_CONNECT` and read the
  bonded list. Resolution of bonded devices behind random addresses varies by phone: verify on a real device.

## GPS
- GPS is the source of the triangle side lengths. Average fixes for about 10 s at each point and show accuracy (±m).
- Never feed raw lat/lon into the formula. Project into a local planar frame in meters relative to P1:
  `x = R * dLon * cos(lat0)`, `y = R * dLat`. Hemisphere and equator then do not matter.
  Tests at lat 0, +45, -45, across the equator and across the antimeridian.
- If accuracy is poor relative to triangle size, warn: walk a wider triangle or enter distances by hand.
- Manual side-length entry exists as a hidden fallback.
- Uneven ground: each capture point has an optional height offset relative to P1 (e.g. "+1.0 m higher",
  stepper in 0.5 m steps, default 0). Base edges then include the height difference. The tetrahedron stays the
  core: height h = 3V/A is the distance from the (tilted) base plane; the apex = foot point on the plane + h
  along the downward normal. Reported depth = vertical distance below P1's standing level. Flat case must give
  exactly the old result.
- The formula cannot tell above from below the triangle plane. Assume below and label it "depth (assumed below)".

## Map and screen
- Online/offline hybrid via osmdroid: tiles viewed while online are cached passively (about 200 MB).
  NO bulk download or prefetch from tile.openstreetmap.org: the OSM tile policy forbids it and osmdroid throws
  TileSourcePolicyException (it crashed the app once). Proper user agent required. Outside cached tiles, meter grid.
- "Offline mode" switch blocks all network access.
- Screen: map or grid, north arrow from compass, scale bar, triangle P1-P2-P3, each device as a round dot
  labelled with its depth only (e.g. "1.8 m"). Two colours only: known (paired) device vs unknown device,
  picked colour-blind safe (e.g. blue vs orange). Small legend. Tap on overlapping dots to expand.
- Lat/lon of the estimated spot shown as text, for radio handoff.

## Screen sizes (crucial)
- Adaptive layout with `WindowSizeClass` (compact / medium / expanded). Compact phone: map on top, controls
  below. Medium/expanded (landscape, foldables, tablets): map and controls side by side.
- Only `dp` for sizes and `sp` for text, no fixed pixel sizes, no hard-coded screen dimensions.
- Edge-to-edge (enforced from targetSdk 35): handle system bar and display cutout insets.
- Support portrait and landscape, survive rotation and fold changes without losing capture state (state in ViewModel).
- Touch targets at least 56 dp for the capture buttons: users may wear gloves, have dirty or cracked screens.
- Must stay usable at font scale 200% and in bright sunlight (high contrast) and in dark theme.
- Compose previews and screenshot tests at small phone (360x640 dp), large phone, landscape, foldable, tablet, font 200%.

## Visual design
- Spacing on a 4/8 dp grid only (4, 8, 12, 16, 24, 32, 48). Related items closer together, unrelated groups about twice as far apart.
- At most 4 text sizes and 2 weights across the app, from the theme's typography; no ad-hoc sizes.
- Values more prominent than their labels: "1.8 m" bigger/bolder than "Depth"; the GPS accuracy number more visible than the word "Accuracy". Use tabular (monospaced) digits for changing numbers so they don't jitter.
- Hierarchy through size, weight and colour, not everything bold. Secondary text uses the theme's onSurfaceVariant, never by lowering contrast below WCAG AA (sunlight).
- Strong colours only where they mean something: error red for failures, known/unknown dot colours, the primary action button.
- Every state designed: empty (before P1, with a one-line hint), recording (progress), error (what to do next), result.
- Primary action in thumb reach at the bottom (already so); never hide key results behind extra taps.
- Not for this app (rescue tool): celebration animations, sparkles, glow, glass/blur effects, gamification. Touch targets stay at 56 dp, not 44.

## Privacy and security
- No accounts, analytics, crash reporting SDKs, cloud or sharing. Data stays in memory, cleared on session end.
- Permissions only: `BLUETOOTH_SCAN` (12+), `ACCESS_FINE_LOCATION` (foreground only),
  `BLUETOOTH` and `BLUETOOTH_ADMIN` with `maxSdkVersion=30`, `INTERNET` (map tiles only),
  optional `BLUETOOTH_CONNECT` (opt-in known devices). Remove `BLUETOOTH_PRIVILEGED`. No background location.
- Request each permission when the user taps the feature that needs it, with a one-line reason.
- `allowBackup=false`. No logging of addresses or locations in release builds.

## User guide (in app)
- Finish all three points within about 5 minutes (BLE addresses may rotate).
- Walk about 15 m (about 20 steps) between points, as far as is safe (see docs/triangle-size.md). Stand still while each point records.
- "No signal does not mean no person."
- Keep the phone's security updates current, turn Bluetooth off when done.

## Commits and tests
- Atomic commits: one logical change each, builds and tests pass at every commit.
- Message: conventional prefix (`feat:`, `fix:`, `refactor:`, `test:`, `build:`, `docs:`), imperative subject, body says why.
- Tests in the same commit as the change. Domain tests use known values, e.g. regular tetrahedron with edge 1
  has volume `sqrt(2)/12`.
- Do not mix Java to Kotlin migration with behaviour changes.

## Environment (WSL, no emulator)
- JDK 17 installed. Android SDK at `~/Android/Sdk` (platform 35, build-tools 35.0.0, platform-tools).
  Point Gradle at it with `sdk.dir` in `local.properties` (gitignored) or `ANDROID_HOME`.
- Machine has 7.5 GB RAM: keep `org.gradle.jvmargs` around `-Xmx2g`.

## Supply-chain security
- Repositories only `google()` and `mavenCentral()`. Pin every dependency and plugin version, no `+` or dynamic versions.
- Gradle wrapper: set `distributionSha256Sum` from the official gradle.org checksum. Verify any downloaded
  distribution or tool against its official checksum before use. Never `curl | sh`.
- Prefer well known libraries only (AndroidX, Kotlin, osmdroid, JUnit, Truth/kotest). Ask before adding anything else.
- Gradle dependency verification is ON (`gradle/verification-metadata.xml`, sha256 for every artifact, `.pom` and
  `.module`, signatures not used). A changed or unknown artifact fails the build. No `<trust>` blanket rules, no
  `--dependency-verification=off`, no per-group exemptions. To add or update a dependency or plugin:
  1. Pin the version in `gradle/libs.versions.toml` (library from AndroidX, Kotlin, osmdroid, JUnit, Truth or ask first).
  2. Regenerate: `./gradlew --write-verification-metadata sha256 help testDebugUnitTest validateDebugScreenshotTest assembleDebug assembleRelease`
     (every task the build uses, so all configurations resolve). Gradle only adds entries; delete stale ones by hand.
  3. Review `git diff gradle/verification-metadata.xml`: only the expected group/name/version should be new.
  4. The generated file trusts whatever is in the local cache, so cross-check the new entries against the checksum
     published by the repository: Google Maven and Maven Central serve `<artifact>.sha256` (older Central files only
     `.sha1`/`.sha512`) next to each file. Do not commit entries you could not compare.
  5. Run a clean build with verification on, then commit the file together with the version change.
- Never commit secrets, keystores or `local.properties`.
- Domain tests run on the JVM (`./gradlew test`) without a device.
- BLE, GPS, compass and UI must be verified on a real phone (adb over Wi-Fi, or USB via usbipd).
  Never claim device behaviour works without that. Use Compose previews / screenshot tests where possible.

## Units
- Domain and storage always in meters (SI). Conversion only at the UI edge through one `UnitFormatter`
  (and one parser for user input such as height offsets). The meters/feet choice is a Settings toggle
  (`AppSettings.unit`, saved with the other settings) and only changes what the formatter prints, including the
  scale bar and grid steps (`MapMath.niceLength(.., unit)`). No unit text in UI code or strings.xml:
  `UnitsGuardTest` fails on any hard-coded unit symbol or word outside `UnitFormatter` (calibration texts about
  the fixed 1 m procedure are the one exception).

## Dropped (user decision 2026-11-20, do not build)
- Height offset UI (hidden 2026-11-19; domain support and tests stay, offset defaults to 0).
- Better triangle than GPS (step counting + compass, typed-in distances, ARCore): the app is a proof of
  concept and GPS accuracy is accepted. Simulated with GPS σ 3 m: see docs/triangle-size.md.
- Hot/cold mode, Mapsforge offline map files.
