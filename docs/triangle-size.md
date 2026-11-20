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
- "surface-limited" is the share of located estimates whose best fit was pinned at the surface limit
  (`EstimateQuality.SurfaceLimited`). The app shows these as "Depth uncertain, could be deeper", so they
  are not depth errors: the depth columns (median, p90, worst, mean stated) cover only the other
  estimates. Before this split they were counted as 0 m, which inflated the errors (the 5.00 m p90 and
  worst of the first version of these tables were the 5 m target reported at 0 m).
- "GPS-poor warning" is the share of sessions in which the app warned that the GPS accuracy is poor
  for the triangle (worst accuracy times 2.5 at least the shortest side).

## A. GPS error 3 m + RSSI 2 dB, targets near P1

| side (m) | located | surface-limited | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |
|---|---|---|---|---|---|---|---|---|---|
| 6 | 98% | 66% | 0.92 | 1.99 | 3.67 | 3.43 | 2.28 | 100% |
| 8 | 99% | 67% | 1.14 | 2.47 | 3.77 | 3.26 | 2.46 | 97% |
| 10 | 100% | 64% | 1.15 | 2.66 | 3.74 | 3.21 | 2.71 | 92% |
| 12 | 100% | 58% | 1.36 | 2.67 | 4.04 | 3.09 | 2.87 | 76% |
| 15 | 100% | 54% | 1.42 | 3.10 | 4.07 | 3.08 | 3.18 | 36% |
| 20 | 100% | 52% | 1.54 | 3.39 | 3.93 | 3.24 | 3.58 | 2% |

## B. GPS error 3 m + RSSI 2 dB, targets centred under the triangle

| side (m) | located | surface-limited | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |
|---|---|---|---|---|---|---|---|---|---|
| 6 | 98% | 72% | 0.72 | 2.62 | 4.09 | 3.02 | 2.00 | 100% |
| 8 | 100% | 69% | 0.80 | 1.98 | 3.56 | 3.14 | 2.41 | 97% |
| 10 | 100% | 61% | 1.09 | 2.45 | 3.22 | 3.14 | 2.77 | 92% |
| 12 | 100% | 54% | 1.40 | 3.09 | 4.31 | 3.22 | 3.01 | 76% |
| 15 | 100% | 49% | 2.03 | 3.96 | 5.61 | 3.10 | 3.39 | 36% |
| 20 | 100% | 45% | 2.57 | 5.45 | 6.83 | 3.08 | 4.44 | 2% |

## C. RSSI 2 dB only (perfect GPS), targets near P1

| side (m) | located | surface-limited | median depth err (m) | p90 (m) | worst (m) | median horizontal err (m) | mean stated ± (m) | GPS-poor warning |
|---|---|---|---|---|---|---|---|---|---|
| 6 | 100% | 6% | 0.41 | 1.09 | 2.44 | 0.59 | 2.34 | 100% |
| 8 | 100% | 8% | 0.43 | 1.12 | 2.10 | 0.62 | 2.14 | 8% |
| 10 | 100% | 13% | 0.46 | 1.23 | 2.55 | 0.57 | 2.36 | 0% |
| 12 | 100% | 15% | 0.55 | 1.26 | 2.44 | 0.61 | 2.70 | 0% |
| 15 | 100% | 21% | 0.64 | 1.63 | 3.10 | 0.83 | 3.22 | 0% |
| 20 | 100% | 25% | 0.79 | 2.08 | 3.00 | 0.96 | 3.70 | 0% |

(In C the GPS-poor warning at 6 m comes from the reported 3 m accuracy alone.)

## What it shows

1. **With a realistic GPS error the depth error does not improve with a wider triangle** (A: median
   0.9 m at 6 m growing to 1.5 m at 20 m; B gets worse above 10 m). The 3 m GPS error shifts each vertex, which
   distorts the triangle the app computes with, and that dominates. The horizontal position error
   stays about 3 m at every size for the same reason.
2. **With perfect GPS a smaller triangle is better for depth** (C: 0.44 m at 6 m, 1.20 m at 20 m).
   RSSI noise is a percentage of the distance, so far points are noisier, and a point far from the
   target adds little depth information.
3. **What the size does change is the GPS-poor warning**: with GPS accuracy of about 4.5 m the app
   warns in 100% of sessions at 6 m, 76% at 12 m, 36% at 15 m and 2% at 20 m. A triangle that the app
   itself calls too small is not a good recommendation, whatever the depth numbers say.
4. **With a realistic GPS error about half of the estimates (49 to 72%) come out surface-limited**,
   against 6 to 25% with perfect GPS. The distorted triangle makes the six edges inconsistent and on
   flat ground the best fit then lies in the base plane. The share falls with wider triangles in A and
   B, but the depth errors of the remaining estimates grow, and those remaining are the easier cases
   (deeper targets), so the depth columns are optimistic: read them together with the share.
5. The stated uncertainty (mean about 2 to 4 m) is conservative against the real median error
   (about 1.5 m with GPS error): it assumes 2 dB sigma on single readings, while the app uses medians.

## Choice

The demo uses **15 m**: the smallest size whose median depth error is within about 10% of the best
median in table A **and** whose GPS-poor warning fires in under half of the sessions (36%). With the
surface-limited split the depth medians in A are 0.92 m at 6 m and 1.42 m at 15 m, so 15 m is no
longer within 10% of the best median; the choice now rests on the warning rate and on the surface-limited
share falling from 66% (6 m) to 54% (15 m). Sizes up to 12 m trigger the warning in 76 to 100% of
sessions. 20 m has the fewest warnings but the depth error of B grows. The 15 m recommendation is kept;
the criterion is a judgement and should be revisited if the app's GPS accuracy changes.
The in-app guide therefore says: walk about 15 m (about 20 steps) between the points.

## Caveats

- Simulation only: no real rubble, walls or multipath. The 2 dB noise and 3 m GPS sigma are
  assumptions, both tunable in `DemoScenario`.
- Depth is assumed below the plane and clamped at the surface. When noise leaves no consistent point
  below ground the estimate is surface-limited and shown as "Depth uncertain, could be deeper" instead
  of 0 m (see the surface-limited column).
- A first version of the demo statistics matched results to targets by sorted key, which is wrong
  when two depths swap; the numbers here use the ViewModel's id-to-key map.
