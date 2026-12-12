# TestNG #3656 baseline

Local commit at measurement: `c89c0a58e578a7a22be6aa6332737cedcdd26f09`. JDK: `JAVA_VERSION="25.0.5.1"` (IMPLEMENTOR="Eclipse Adoptium"). OS: Microsoft Windows NT 10.0.19045.0. CPU: `AMD Ryzen 7 4800H with Radeon Graphics`.
RAM: 15.36 GiB; available before run: 3.59 GiB. Heap limit: 2g. Reports: True. Repetitions: 3.

All invocations passed; each cell below is the median across repeats. Ranges and individual measurements are in raw.csv.

| Tests | Workload | Method entries | Total ms | Total range ms | To context start ms | Context to first ms | Invocation window ms | After last ms | Peak heap MiB | Peak process MiB | Reports MiB |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 100 | data | 1 | 694.9 | 585.4–798.0 | 248.8 | 50.6 | 55.0 | 342.4 | 31.1 | 96.7 | 0.3 |
| 100 | factory | 100 | 731.1 | 656.6–938.6 | 332.1 | 55.1 | 79.8 | 278.1 | 46.1 | 103.3 | 0.3 |
| 100 | plain | 1 | 935.7 | 828.8–1648.1 | 268.2 | 49.8 | 62.0 | 600.1 | 32.1 | 95.0 | 0.3 |
| 1,000 | data | 1 | 1244.3 | 1200.9–1571.9 | 265.6 | 50.7 | 207.9 | 734.1 | 52.6 | 144.4 | 2.3 |
| 1,000 | factory | 1000 | 1503.6 | 1419.6–1824.1 | 465.9 | 70.3 | 270.3 | 751.4 | 111.8 | 230.0 | 2.0 |
| 1,000 | plain | 1 | 1102.4 | 1030.3–1397.2 | 228.2 | 44.8 | 219.1 | 610.3 | 52.9 | 142.1 | 2.0 |
| 10,000 | data | 1 | 3610.2 | 3300.4–3633.7 | 274.4 | 57.8 | 539.2 | 2432.3 | 155.4 | 292.2 | 22.3 |
| 10,000 | factory | 10000 | 5205.2 | 4823.0–7314.4 | 1645.2 | 159.3 | 587.2 | 2813.3 | 204.9 | 400.3 | 19.4 |
| 10,000 | plain | 1 | 3374.7 | 3372.0–3643.2 | 261.8 | 43.7 | 570.0 | 2559.3 | 152.1 | 298.9 | 18.7 |
| 100,000 | data | 1 | 16106.4 | 16091.9–17546.4 | 253.1 | 51.0 | 1574.7 | 14251.6 | 575.9 | 880.8 | 223.3 |
| 100,000 | factory | 100000 | 19115.4 | 18459.9–19776.8 | 3858.2 | 560.0 | 2439.3 | 12318.9 | 865.6 | 1037.8 | 194.1 |
| 100,000 | plain | 1 | 21527.5 | 17180.1–23786.4 | 1917.6 | 255.0 | 1971.3 | 14895.2 | 503.6 | 834.5 | 187.0 |

JDK vendor, benchmark checksum, Gradle distribution, JVM flags, warmup count, parallelism, and the ASCII Windows build identifier were added to environment.json after the run from the unchanged JDK and runner configuration.

The local commit shown above was recorded during measurement and may differ from the published commit. The benchmark source and TestNG jar SHA-256 values in environment.json identify the measured files.

To context start includes TestNG setup and discovery; it is not a pure discovery measurement. Context to first includes test setup. After last invocation includes report generation. Peak values are sampled and can miss brief spikes. These are local baseline results, not a cross-machine performance claim.
