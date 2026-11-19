# Triangle size: what the simulation says

How far apart should the three points be? This note records a parameter sweep
(`TriangleSizeSweepTest`, debug unit tests, reproducible with
`./gradlew testDebugUnitTest --tests TriangleSizeSweepTest`; the SWEEP lines are in the test report).

## Method

- The real `CaptureViewModel` runs on the demo sensors (`DemoScenario`) in virtual time.
- The user truly stands at the triangle vertices (P2 about `side` east, P3 about `side` north of P1).
  RSSI is computed from the true positions with the app's own log-distance model plus Gaussian noise
  of 2 dB on every sample (median of about 20 samples per point, as in the app).
- Variant A and B add a GPS position error per point, 2D Gaussian, sigma 3 m per axis (reported
  accuracy 4.5 m). The app only sees the shifted fixes. Variant C has perfect GPS.
- Three targets at depths 1.5, 3.0 and 5.0 m. Same 100 seeds for every size, so 300 estimates per row.
- A: targets at fixed positions near P1 (3.0, 2.5), (5.0, 4.0), (2.0, 5.5) m. B: the same targets
  shifted so their centre is under the triangle's centre. C: as A.
- "GPS-poor warning" is the share of sessions in which the app warned that the GPS accuracy is poor
  for the triangle (worst accuracy times 2.5 at least the shortest side).

## A. GPS error 3 m + RSSI 2 dB, targets near P1

| side (m) | located | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |
|---|---|---|---|---|---|---|---|
| 6 | 98% | 1.54 | 5.00 | 5.00 | 3.43 | 1.83 | 100% |
| 8 | 99% | 1.80 | 5.00 | 5.00 | 3.26 | 1.98 | 97% |
| 10 | 100% | 1.63 | 5.00 | 5.00 | 3.21 | 2.23 | 92% |
| 12 | 100% | 1.67 | 5.00 | 5.00 | 3.09 | 2.40 | 76% |
| 15 | 100% | 1.66 | 5.00 | 5.00 | 3.08 | 2.64 | 36% |
| 20 | 100% | 1.80 | 5.00 | 5.00 | 3.24 | 2.95 | 2% |

## B. GPS error 3 m + RSSI 2 dB, targets centred under the triangle

| side (m) | located | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |
|---|---|---|---|---|---|---|---|
| 6 | 98% | 1.50 | 5.00 | 5.00 | 3.02 | 1.58 | 100% |
| 8 | 100% | 1.50 | 5.00 | 5.00 | 3.14 | 1.91 | 97% |
| 10 | 100% | 1.50 | 5.00 | 5.00 | 3.14 | 2.25 | 92% |
| 12 | 100% | 1.84 | 5.00 | 5.00 | 3.22 | 2.57 | 76% |
| 15 | 100% | 2.49 | 5.00 | 5.61 | 3.10 | 2.90 | 36% |
| 20 | 100% | 2.92 | 5.00 | 6.83 | 3.08 | 3.75 | 2% |

## C. RSSI 2 dB only (perfect GPS), targets near P1

| side (m) | located | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |
|---|---|---|---|---|---|---|---|
| 6 | 100% | 0.44 | 1.33 | 3.00 | 0.59 | 2.31 | 100% |
| 8 | 100% | 0.48 | 1.32 | 3.00 | 0.62 | 2.10 | 8% |
| 10 | 100% | 0.54 | 1.50 | 3.00 | 0.57 | 2.29 | 0% |
| 12 | 100% | 0.67 | 1.50 | 3.00 | 0.61 | 2.58 | 0% |
| 15 | 100% | 0.88 | 2.03 | 3.10 | 0.83 | 3.00 | 0% |
| 20 | 100% | 1.20 | 3.00 | 5.00 | 0.96 | 3.35 | 0% |

(In C the GPS-poor warning at 6 m comes from the reported 3 m accuracy alone.)

## What it shows

1. **With a realistic GPS error the depth error does not improve with a wider triangle** (A: median
   1.5 to 1.8 m at every size; B gets worse above 10 m). The 3 m GPS error shifts each vertex, which
   distorts the triangle the app computes with, and that dominates. The horizontal position error
   stays about 3 m at every size for the same reason.
2. **With perfect GPS a smaller triangle is better for depth** (C: 0.44 m at 6 m, 1.20 m at 20 m).
   RSSI noise is a percentage of the distance, so far points are noisier, and a point far from the
   target adds little depth information.
3. **What the size does change is the GPS-poor warning**: with GPS accuracy of about 4.5 m the app
   warns in 100% of sessions at 6 m, 76% at 12 m, 36% at 15 m and 2% at 20 m. A triangle that the app
   itself calls too small is not a good recommendation, whatever the depth numbers say.
4. The stated uncertainty (mean about 2 to 4 m) is conservative against the real median error
   (about 1.5 m with GPS error): it assumes 2 dB sigma on single readings, while the app uses medians.

## Choice

The demo uses **15 m**: the smallest size whose median depth error is within about 10% of the best
median in table A (best 1.54 m at 6 m, 15 m is 1.66 m, +8%) **and** whose GPS-poor warning fires
in under half of the sessions (36%). Sizes 6, 10 and 12 m also meet the 10% rule but trigger the
warning in 76 to 100% of sessions; 8 m is 17% above the best median and also warns in 97%. 20 m has
the fewest warnings but is 17% above the best median.
The in-app guide therefore says: walk about 15 m (about 20 steps) between the points.

## Caveats

- Simulation only: no real rubble, walls or multipath. The 2 dB noise and 3 m GPS sigma are
  assumptions, both tunable in `DemoScenario`.
- Depth is assumed below the plane and clamped at the surface, so the 5 m target is sometimes
  estimated at 0 m (that is the 5.00 m p90 and worst error).
- A first version of the demo statistics matched results to targets by sorted key, which is wrong
  when two depths swap; the numbers here use the ViewModel's id-to-key map.
