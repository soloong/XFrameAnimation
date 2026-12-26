# Demo compiler example

This record compares the original PNG sequence with its generated compact atlas.
It is a build-output comparison, not an Android memory or frame-rate benchmark.

- Source: `demo/src/main/res/drawable/orbit_atlas.xml`
- Input: 16 unique PNGs, each 256 × 256 pixels, 60 ms per frame.
- Output: a 427 × 269 atlas with a binary frame index.

| Encoded files | Bytes |
| --- | ---: |
| Original PNG sequence | 41,593 |
| Compact atlas PNG | 15,164 |
| Compact frame index | 3,989 |
| PNG + index total | 19,153 |

The combined generated files are 54.0% smaller than the unique source PNG files.
The demo APK intentionally contains all four modes, so this is not a 54.0% APK reduction.

Auto retains Lazy for this animation because the atlas needs 10 region draws per
frame on average, above its budget of 6. This illustrates why the build considers
draw costs as well as packing savings. The atlas remains available in explicit
Atlas and Both modes.

Compiler report:

```text
drawable_orbit_auto lazy: draw budget [0dpi 256x256 frames=16 ms=960 lazyEst=1310720 atlas=459452 draws=10.00/12] sourceBytes=41593 atlasFiles=19153
```

Reproduce from the repository root:

```sh
./gradlew :demo:stageXFrameResources
cat demo/build/generated/xframe/compiled/auto.txt
```

Generated files are under `demo/build/generated/xframe/compiled/assets/xframe/`.
See `compiler/Auto.java` for the budgets and `compiler/Compact.java` for packing
and frame reconstruction verification.
