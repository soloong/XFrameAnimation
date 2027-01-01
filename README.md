# XFrameAnimation

**English** · [简体中文](README.zh-CN.md) · [Demo](demo/src/main/java/io/github/soloong/xframe/demo/DemoActivity.java) · [License](#license) · [Maven Central · 0.1.2](https://central.sonatype.com/artifact/io.github.soloong/xframe/0.1.2)

**Play PNG frame animations without keeping every decoded frame in memory.** Keep your Android `animation-list` and start with **Lazy** for on-demand decoding. Choose **Atlas** when repeated playback justifies packing reusable pixels into a shared sheet.

[Lazy vs Atlas](#lazy-vs-atlas-which-player-should-i-use) · [Compiler role](#where-the-compiler-fits) · [Run the demo](#run-the-demo) · [Integration](#integration) · [Playback](#playback) · [Choosing a mode](#choosing-a-mode) · [Compiler](#compiler) · [Testing](#testing)

## Android compatibility

**The runtime library supports Android 4.4 / API 19 and later**, including both Lazy and Atlas playback.

| Component | Requirement |
| --- | --- |
| `xframe` AAR / runtime library | Android 4.4 / API 19+ |
| Demo APK | Android 7.0 / API 24+ |
| Atlas compiler | Standalone compiler requires JDK 8+ on the build machine. The demo uses JDK 11 for Gradle. |

The demo's minimum SDK is independent of the library's. Applications targeting Android 4.4 can integrate the AAR directly. For Android 4.4, use **v0.1.1 or later**; the initial v0.1.0 AAR was packaged with minSdk 24. XML loading uses the legacy inflation APIs on API 19–20 and themed APIs on API 21+.

## See it and try it

![Demo source animation: a sixteen-frame rotating trail](docs/images/orbit.gif)

Source-animation preview: 16 frames at 60 ms each. Install the demo to switch between Lazy, Atlas, Both and Auto and inspect the selected player.

**[Download demo APK](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.2/xframe-demo-v0.1.2.apk)** · **[Download AAR](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.2/xframe-v0.1.2.aar)** · [v0.1.2 release](https://github.com/soloong/XFrameAnimation/releases/tag/v0.1.2)

The demo requires Android 7.0 / API 24 or later. Integration and source-build instructions follow below.

## Why trade a small increase in CPU time for lower memory use?

A screen can stutter before an animation even starts. On a cold load, Android's `AnimationDrawable` can resolve and decode the PNG frames while inflating the list. When this happens on the main thread, the work competes with layout, input and drawing. At 60 Hz the entire UI has about **16.7 ms** per refresh. The playback Jank numbers below cover the post-warm-up window, after synchronous creation.

Moving loading to a worker helps responsiveness. **How many decoded frames stay alive** is a separate decision. At 512×512 in ARGB_8888, each distinct full-size frame needs 1 MiB of pixels. Sixty frames need **60 MiB**. Three different sequences loaded together could hold **180 MiB** before other screen content or temporary allocations. Even small PNG files can exhaust the available memory and cause an `OutOfMemoryError`. These are [decoded bitmap estimates](https://developer.android.com/topic/performance/graphics/load-bitmap) at source resolution.

**Lazy trades some playback CPU for room to load the rest of the screen.** It prefetches frames on a worker and reuses bitmap storage as old frames leave the cache. In the original orbit benchmark, Lazy’s added process PSS at the end of playback was **58% lower** than the system player’s. In the newer CPU and Jank run, Lazy used **16.8 more process CPU ms per second**. At almost the same animation change rate (14.99 vs. 15.00/s), the median process CPU cost per observed change rose from 5.52 to 6.64 ms (+1.12 ms, about 20%). A heavier decode workload or several animations playing together can delay frame changes and increase power use.

### Can Lazy replace AnimationDrawable?

For a PNG `animation-list` shown in a View with `start()`, `stop()`, per-frame durations and one-shot or looping playback, **yes**. Keep the XML and PNGs, omit `xframe:precompile`, and load through [the XFrame preloader](#playback). Attach the returned drawable to the View and use `XFrameDrawable` or `Animatable` for playback. No compiler is required. Remove any direct reference to the list in `android:src` or `android:background` so the platform does not inflate it first.

The ordinary synchronous Lazy inflater prepares the first frame on its caller. Use the preloader to keep that work off the main thread. Lazy is a separate class. Code that casts to `AnimationDrawable`, adds arbitrary drawables via `addFrame()` or uses vector or selector frames needs a different migration. For tiny animations that already fit comfortably, the platform player is a reasonable choice.

### A reproducible compiler result

For the same sixteen 256×256 PNG frames, original files total **41,593 bytes**. With JDK 11, the generated atlas PNG and index total **19,153 bytes**, a **54.0% reduction in encoded file size**.

This atlas needs ten region draws per frame on average, above Auto's draw budget, so Auto selects Lazy. The decision accounts for playback costs as well as packing savings. [Raw figures, report and reproduction commands](docs/compiler-example.md). This compares source PNGs with atlas/index files, not the complete APK size.

### Playback benchmark on an Android 12 emulator

**Setup.** API 31 ARM64 emulator at 60 Hz with SwiftShader software graphics, one 256×256 px ImageView in the debug demo, and the same 16 orbit frames at 60 ms each. System and Lazy used the original list. Atlas used the compiled equivalent, which draws ten regions per source frame on average. Each player ran in three fresh app processes, with the order rotated. [Raw trials and medians](docs/playback-benchmark.tsv).

#### CPU time

| Player | Synchronous load (ms) | Playback window (wall ms) | Process CPU in window (ms) | Process CPU (ms/s) | Process CPU per observed change (ms) |
| --- | ---: | ---: | ---: | ---: | ---: |
| `AnimationDrawable` | 6.75 | 5002 | 414 | 82.8 | 5.52 |
| `LazyAnimationDrawable` | 3.50 | 5001 | 498 | 99.6 | 6.64 |
| `AtlasAnimationDrawable` | 4.27 | 5002 | 699 | 139.7 | 8.42 |

- **Window CPU** is the change in `Process.getElapsedCpuTime()` across roughly **5 s of playback after 2 s of warm-up**. It sums CPU running time across app threads, including work such as prefetch and decode. Loading, warm-up, GPU time, and work done outside the app process are outside this CPU figure. Dividing by actual wall seconds gives **CPU ms/s**. For scale, 100 ms/s is about 10% of one fully busy core.
- **CPU per observed change** divides each trial’s whole-process CPU time by its animation frame-index changes observed in `ImageView.onDraw()`. For example, Lazy’s second trial used 498 CPU ms over 5.002 s and changed frames 75 times, or 99.6 CPU ms/s and 6.64 CPU ms per change. It is an amortized CPU cost. It has no per-draw timing, UI-thread breakdown, or frame deadline information.

Synchronous load measures Drawable creation only. Lazy can defer work, so the load column gives no time-to-first-display measurement. CPU figures are medians of three runs.

#### Process memory across the entire playback

PSS is the memory attributed to the app process, including its proportional share of shared pages. Each value below subtracts the same run’s empty-view baseline. The first data column preserves the original orbit results measured at the end of playback. The remaining columns are from new memory runs. Those runs use the same orbit setup and three fresh processes per player. They run separately from CPU and Jank collection so periodic PSS reads stay out of those measurements. [Memory samples for all nine runs](docs/playback-memory.tsv).

| Player | Original end-of-playback PSS increase (KiB, min–max) | New PSS increase after loading (KiB) | New PSS increase during seconds 2–7 (KiB) | New sampled peak PSS increase, seconds 0–7 (KiB, min–max) |
| --- | ---: | ---: | ---: | ---: |
| `AnimationDrawable` | 3,364 (3,323–3,368) | 2,567 | 2,859 | 2,975 (2,958–3,044) |
| `LazyAnimationDrawable` | 1,406 (1,318–1,490) | 429 | 1,444 | 1,490 (1,475–1,682) |
| `AtlasAnimationDrawable` | 1,400 (1,383–1,437) | 624 | 927 | 1,019 (1,004–1,068) |

The runner takes one reading after Drawable creation and attachment, then samples every 500 ms from playback start through about 7 s. Each row reports the median of the three runs. For the steady segment, each run contributes its median from 2 s onward. For the sampled peak, each run contributes its largest playback reading. A 500 ms interval can miss short spikes, and the table does not establish the peak during synchronous loading or memory allocated outside the app process.

For bitmap budgeting, add the allocations that can coexist: **decoded resident frames, the current frame, prefetch and decode buffers, and reusable bitmaps**, counting shared storage once. One original 256×256 ARGB_8888 frame contains 256 KiB of pixels; sixteen distinct decoded frames would contain 4 MiB if resident at once. Atlas uses a shared orbit bitmap of about 449 KiB plus any per-player reconstruction buffers. These examples describe pixel storage; the table measures the whole app process across a playback run.

#### Animation frame changes and window Jank

| Player | Observed animation changes/s | Late / measured app-window frames | Window Jank |
| --- | ---: | ---: | ---: |
| `AnimationDrawable` | 14.99 | 4/225 | 1.78% |
| `LazyAnimationDrawable` | 15.00 | 1/225 | 0.44% |
| `AtlasAnimationDrawable` | 16.59 | 3/344 | 0.87% |

The source animation requests **16.67 changes/s**. Observed changes measure media playback inside `ImageView.onDraw()`; 60 Hz describes the emulator display. The Jank denominator is the window frames with a valid deadline whose intended VSync landed in the playback window, excluding first draws. A frame is late when `TOTAL_DURATION >= DEADLINE`. The table pools the three trials for Jank. There were no lost frame-metrics callbacks in these runs. The runner prints `NA` on pre-API 31 devices, when no deadline samples are available, or when the listener reports missing samples. [Android FrameMetrics](https://developer.android.com/reference/android/view/FrameMetrics).

The Jank metric measures app-window deadline misses. Animation frame-index changes can be delayed or skipped even when the window meets its deadline, and this benchmark does not track physical presentation. The software-rendered emulator results characterize orbit; use the same procedure on target hardware before making a player choice.

<details>
<summary>Reproduce with JDK 11, adb and Python 3</summary>

Replace SERIAL with an unlocked device's serial from `adb devices`. The [runner](scripts/benchmark.py) force-stops the demo between samples and prints individual results and medians.

```sh
./gradlew :demo:assembleDebug
adb -s SERIAL install -r demo/build/outputs/apk/debug/demo-debug.apk
python3 scripts/benchmark.py SERIAL
python3 scripts/benchmark.py SERIAL --memory
```

</details>

## Lazy vs Atlas: which player should I use?

XFrameAnimation provides **two runtime players**, a **shared playback controller**, and **one build-time toolchain**:

| Component | Input | Responsibility | Runs on |
| --- | --- | --- | --- |
| [`LazyAnimationDrawable`](xframe/src/main/java/io/github/soloong/xframe/animation/LazyAnimationDrawable.java) | Original `animation-list` and separate frame images | Decode frames as needed, prefetch the next frame, cache a limited working set and reuse bitmap storage | Android device |
| [`AtlasAnimationDrawable`](xframe/src/main/java/io/github/soloong/xframe/animation/AtlasAnimationDrawable.java) | Compiled atlas PNG and matching `.idx` | Read frame timing and region coordinates, then draw frames from the decoded atlas | Android device |
| [`MirrorFrameAnimation`](xframe/src/main/java/io/github/soloong/xframe/animation/MirrorFrameAnimation.java) | Lazy or Android `AnimationDrawable` | Show one player’s current frame in several Views on a shared playback clock | Android device |
| [`compiler/`](compiler) | Original frame-list XML and PNGs | Crop, partition, deduplicate and pack pixels; generate the atlas, index and resource metadata | Build machine, before APK packaging |

### LazyAnimationDrawable: limit memory while keeping original frames

Use **Lazy** when you want to keep the original PNG sequence and avoid decoding the entire animation into memory upfront. It reads the frame list, decodes frames on the decode worker as needed, prefetches the next frame and retains a bounded cache plus reusable bitmap storage. The ordinary XML-loading path also prepares the first frame; `fromFixedSize()` can defer decoding until playback and request a target size.

- **Main benefit:** decoded-frame memory follows a working set rather than the sum of every source frame.
- **Best for:** long sequences, large frames, infrequent animations, sequences whose frames differ substantially, or simple integration without resource preprocessing.
- **Tradeoff:** a cache miss still needs image decoding. Bitmap reuse reduces allocations but does not remove decoding work.
- **Compiler required?** No. Add the runtime library, keep the original frame-list resources and load them through XFrame.

The cache is not the player's entire memory footprint: also account for the displayed frame, in-flight decoding and reusable bitmaps. The compiler's five-frame estimate is an Auto-selection heuristic, not a fixed memory contract for Lazy.

### AtlasAnimationDrawable: move pixel preparation into the build

Use **Atlas** to avoid decoding a separate source PNG as playback advances. It loads a packed atlas bitmap and the matching binary index, then draws each frame using indexed regions. The index preserves original canvas size, region destinations, frame durations, density and one-shot behavior.

This is more than placing complete frames side by side. The compiler removes transparent margins, partitions visible content, deduplicates identical tiles and can reuse pixel-identical rectangles across adjacent frames. Each output frame has its own complete region mapping, so drawing a frame does not require replaying previous frames.

- **Main benefit:** replace per-frame image decoding with indexed atlas drawing; shared content can also reduce packed pixel area.
- **Best for:** frequently replayed effects, sparse transparent animations, sequences with reusable static regions, and animations that fit within the atlas budgets.
- **Tradeoff:** the decoded sheet remains resident while referenced, and a frame may require multiple region draws. Dense, highly varied or very long sequences can be a better fit for Lazy.
- **Compiler required?** Yes: Atlas needs a generated PNG and its matching `.idx`. You can use the Gradle integration or generate the pair separately and package it in assets.

Players created from the **same `Sheet`** share its bitmap and index while keeping independent clocks and callbacks. Some density-adjusted paths also allocate a per-player reconstruction buffer; include `getBufferByteCount()` when estimating total bitmap memory.

### MirrorFrameAnimation for synchronized playback across Views

Use [`MirrorFrameAnimation`](xframe/src/main/java/io/github/soloong/xframe/animation/MirrorFrameAnimation.java) to show the same animation in several places on the same screen, such as two sides of an effect. The controller schedules one player through `Choreographer` and forwards frame invalidations to all attached Views. Each View draws the shared current frame using its own wrapper and size.

The design is useful when a recurring effect, such as the same animated avatar on several chat messages, needs to stay in sync across multiple Views. The source player owns timing and decoding. Each View has its own wrapper and uses its own bounds, opacity, or orientation. [Original article on synchronized frame animation](https://juejin.cn/post/7325629654328967220).

<img src="docs/images/mirror-demo.gif" width="480" alt="The same animation in a large ImageView and a smaller View background, advancing together">

To try this screen, [install the Demo APK](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.2/xframe-demo-v0.1.2.apk) and choose **Open Mirror Demo**. A 128 dp ImageView and a 72 dp View background show the same frame at the same time. Both face the same way by default. The flip and dim switches affect only the smaller preview.

On the UI thread, bind both previews to the same controller. The example uses a plain PNG `animation-list` for `R.drawable.pulse`. Keep `mirror` in an Activity or Fragment field.

```java
import android.graphics.Matrix;
import io.github.soloong.xframe.animation.MirrorFrameAnimation;

mirror = new MirrorFrameAnimation(getResources(), R.drawable.pulse,
        true, 256, 256);
mirror.syncDrawable(bannerPreview, Matrix.ScaleToFit.CENTER);
mirror.syncDrawable(statusBadge, Matrix.ScaleToFit.CENTER);
mirror.start();
```

The constructor’s boolean selects Lazy (`true`) or Android’s `AnimationDrawable` (`false`). The dimensions set the source bounds in pixels. The two-argument `syncDrawable` preserves the original orientation. Rebinding a View updates its scale and flip without replacing its wrapper or resetting its opacity and color filter. To flip only the badge, call `syncDrawable(statusBadge, Matrix.ScaleToFit.CENTER, true)`. Use `unsyncDrawable(view)` to detach one View while the others continue playing, and call `stop()` and detach the previews when leaving the screen.

The controller supports Lazy and Android `AnimationDrawable`. For Atlas playback with independent start times, create separate players from one shared `Sheet`.

### A practical starting point

| Situation | Start with |
| --- | --- |
| Small, rarely used animation with ample memory and fast loading | Platform AnimationDrawable |
| Existing PNG lists, multiple distinct effects on one screen, or no build-time tool | Lazy |
| Long sequence with little repeated content | Lazy |
| Frequent loops with sparse or repeated content and few regions per frame | Atlas |
| Several Views showing the same source animation in sync | MirrorFrameAnimation |
| Multiple views playing the same compact effect on independent clocks | Atlas players from one shared `Sheet` |
| Try Atlas while retaining the original frames as a loading fallback | Both mode |
| Let the build choose based on packing, memory, timing and draw budgets | Auto mode |

**Both and Auto are resource-selection modes, not additional Drawable implementations.** Both loads Atlas first and falls back to Lazy if the atlas cannot be loaded. Auto chooses one representation during the build; it does not change player type during playback.

## Where the compiler fits

The **players optimize playback**, while the **compiler prepares resources before playback**. It is a host-side Java image-processing toolchain, not an Android runtime service, annotation processor or Java/Kotlin source compiler.

```mermaid
flowchart LR
    A[Original animation-list and PNGs] --> L[Lazy player on device]
    A --> C[Build-time compiler]
    C --> P[Atlas PNG and binary index]
    C --> X[Generated animation-list metadata]
    P --> R[Atlas player on device]
    X --> R
```

You can use Lazy without the compiler. To use Atlas, generate the assets before packaging; adding the runtime AAR alone does not produce an atlas. With `xframe.gradle`, opting an XML list into `atlas`, `both` or `auto` runs the compiler and stages the generated resources automatically.

Despite its name, **`AtlasAnimationDrawable.Preloader` is the shared loading entry point for both players**. It delegates to `LazyAnimationDrawableInflater`, which inspects the XML metadata and returns a `LazyAnimationDrawable` or `AtlasAnimationDrawable` through `XFrameDrawable`. The class name of the preloader does not force Atlas playback.

## Run the demo

Open the repository root in Android Studio, select JDK 11 for Gradle, install Android SDK Platform 32 and Build Tools 30.0.3, then run **demo** on Android 7.0 or later. The project uses Android Gradle Plugin 7.2.2 and Gradle 7.3.3. No account or network permission is needed for playback.

```sh
git clone https://github.com/soloong/XFrameAnimation.git
cd XFrameAnimation
./gradlew :demo:assembleDebug :xframe:assembleRelease
./gradlew :demo:installDebug
adb shell am start -n io.github.soloong.xframe.demo/.DemoActivity
```

Use `gradlew.bat` on Windows. Only the last two commands require a device. The APK is in `demo/build/outputs/apk/debug/demo-debug.apk` and the AAR is in `xframe/build/outputs/aar/xframe-release.aar`.

Switch between **Lazy**, **Atlas**, **Both** and **Auto**. All four lists use the same rotating trail of 16 dots, with 16 frames at 60 ms each. One loop takes 960 ms. The label below the preview shows the actual player. Stop playback, replay from the beginning, or switch modes during a load. The demo includes English and Simplified Chinese labels.

The demo keeps all four lists in one APK for comparison. Lazy and Both reference the original PNGs, so this APK cannot measure the size of an atlas-only release.

## Integration

### Maven Central

The `xframe` 0.1.2 runtime includes Lazy, Atlas and synchronized multi-View playback through `MirrorFrameAnimation`. It supports API 19 and later. Enable AndroidX. Check that `settings.gradle.kts` includes both repositories, then add the dependency to your app module.

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.soloong:xframe:0.1.2")
}
```

The dependency is sufficient for playing existing frames or precompiled atlases. To generate atlases during the build, also include [compiler](compiler) and [xframe.gradle](xframe.gradle).

### Local module or AAR alternatives

| Path | Purpose |
| --- | --- |
| [xframe](xframe) | Android library, XML attributes, players, preload queue and bitmap cache |
| [compiler](compiler) | JDK tools for PNG packing, region sharing and frame verification |
| [xframe.gradle](xframe.gradle) | Optional app-side resource staging before Android resource merging |
| [demo](demo) | Standalone Java activity, four XML lists and original PNG frames |
| [tests/verify.py](tests/verify.py) | Temporary Android consumer built with generated test inputs |

For a local module integration, copy `xframe/`, `LICENSE`, `NOTICE` and `LICENSES/` to your project root. The library packages the notices in the AAR. Enable AndroidX and use Google Maven and Maven Central. Alternatively, add the built AAR to `app/libs/` and use `implementation files('libs/xframe-release.aar')` instead of the module dependency.

```groovy
// settings.gradle
include ':xframe'

// app/build.gradle
dependencies {
    implementation project(':xframe')
}
```

### Optional atlas compilation

For automatic compilation, copy `compiler/` and `xframe.gradle` to the root and apply the script **after** configuring the Android application module.

```groovy
apply from: rootProject.file('xframe.gradle')
```

The script expects the standard `src/main/res` layout and replaces the main resource source directory with a generated copy. Keep custom resource roots or flavor-specific lists separate and review the merged output. The compiler runs on the host JDK. It does not ship in the Android runtime.

## Playback

Place two equal-size PNGs named `pulse_0.png` and `pulse_1.png` in `app/src/main/res/drawable-nodpi/`. Save the following as `app/src/main/res/drawable/pulse.xml`. The durations are in milliseconds.

```xml
<animation-list xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:xframe="http://schemas.android.com/apk/res-auto"
    android:oneshot="false"
    xframe:precompile="both">
    <item android:drawable="@drawable/pulse_0" android:duration="80"/>
    <item android:drawable="@drawable/pulse_1" android:duration="120"/>
</animation-list>
```

Use the XFrame loader for generated lists. The platform's drawable inflater does not interpret XFrame atlas metadata. Without the Gradle script the original list plays through Lazy.

```java
import io.github.soloong.xframe.animation.AtlasAnimationDrawable;
import io.github.soloong.xframe.animation.XFrameDrawable;

// In an Activity, after setContentView. Keep loader as a field for cleanup.
loader = new AtlasAnimationDrawable.Preloader(getResources(), (id, player) -> {
    if (player != null) {
        preview.setBackground(player);
        player.start();
    }
});
XFrameDrawable cached = loader.getOrLoad(R.drawable.pulse);
if (cached != null) {
    preview.setBackground(cached);
    cached.start();
}
```

Here `preview` is a View and `loader` is an `AtlasAnimationDrawable.Preloader`. Call `getOrLoad` on the main thread. A cache hit returns synchronously without a callback. On a miss, duplicate requests for the same ID share one load. The callback runs on the main thread and can receive null. If users can switch animations, check the returned ID before applying it, as in the demo.

- Attach a player before calling `start()`. Use `stop()`, remove its background and call `loader.clear()` when the view leaves the screen. Clearing drops pending deliveries and cached references.
- For independent playback in multiple Views, create separate players from `getConstantState().newDrawable()`. A shared atlas sheet owns the bitmap and frame index. Each player owns its clock and callback.
- Read `getFrameCount()`, `getCurrentFrame()`, `getDuration(index)`, `getDuration()` and `isOneShot()` on either player. Repeated images retain their individual durations.
- For a synchronous load on a worker thread, use `LazyAnimationDrawableInflater.getDrawable(resources, R.drawable.pulse, null)`. Check the result before posting it to the UI thread.

## Choosing a mode

| XML value | Runtime player | Compiler needed | Packaged resources / selection |
| --- | --- | --- | --- |
| omitted or `lazy` | `LazyAnimationDrawable` | No | Original XML and images; decode on demand |
| `atlas` | `AtlasAnimationDrawable` | Yes | Generated XML, atlas PNG and index; unusable atlas returns null |
| `both` | Atlas first, Lazy as a loading fallback | Yes | Retain original items/images as well as atlas assets |
| `auto` | Lazy or Atlas, chosen during the build | Yes | Package the selected representation; inspect `auto.txt` for the decision |

These compiler-enabled rows describe the generated resources. Without the build script or separately generated atlas metadata, an original XML list still loads through Lazy, even if it declares `atlas`, `both` or `auto`.

Auto evaluates each list independently. It does not switch players during playback. The thresholds in [Auto.java](compiler/Auto.java) are heuristics.

1. Require at least six frames, more than two unique files, a single PNG directory, matching dimensions and at most 16 × 1024² total source pixels.
2. Try a single page up to 2048 × 2048. Require an average frame duration of at most 125 ms and at least 250,000 source pixels per second.
3. The atlas may occupy up to half the combined frame area. Allow at most six draws per frame on average and twelve for any frame.
4. Estimate Lazy memory as five ARGB_8888 frames. Limit the atlas to 3 MiB and twice that Lazy estimate. Encoded PNG and index growth must stay within 384 KiB relative to the unique source files.

**Example.** The demo produces an atlas candidate with ten draws per frame on average. Auto keeps Lazy because the draw budget is exceeded, even though the packed pixels use less space. The test fixture uses small moving squares and selects Atlas. These are build results, not device performance benchmarks.

## Compiler

### What the compiler generates

The build pipeline starts from your original XML and PNG files:

1. Read frame order, durations, density and one-shot settings; validate the PNG inputs.
2. Remove transparent margins, split visible content and identify reusable regions across frames.
3. Deduplicate identical tiles and pack them into a single atlas page with filtering padding.
4. Write the atlas PNG and `.idx`: each frame records its region mappings and duration. Repeated pixels share storage without removing timeline entries.
5. Reconstruct every frame from the packed data and compare it with the normalized source pixels; fully transparent pixels are normalized during compilation.
6. Generate rewritten XML carrying `xframeAtlas`. The Gradle script stages resources and omits eligible original frame files after direct-reference checks.

The `.idx` is essential: it tells the player which atlas rectangles belong to each frame, where to draw them on the original canvas and how long that frame lasts. A PNG alone is not a playable Atlas animation. Conversely, the original source XML/PNGs remain the editable inputs, so you can regenerate assets after a designer changes a frame.

### Tool responsibilities

| File | Responsibility |
| --- | --- |
| [`Precompile.java`](compiler/Precompile.java) | Batch entry point: scan opted-in XML lists, run packing/Auto selection and write replacement XML plus reports |
| [`Pack.java`](compiler/Pack.java) | Standalone packing entry point; load and validate source frames, prepare frame metadata and invoke compact packing |
| [`Compact.java`](compiler/Compact.java) | Split visible regions, deduplicate tiles, lay out a page, write compact PNG/index and verify reconstructed frames |
| [`Shared.java`](compiler/Shared.java) | Find pixel-identical rectangles in adjacent frames and propose region reuse |
| [`Auto.java`](compiler/Auto.java) | Choose Lazy or Atlas at build time using memory, packing, timing, draw and package-growth budgets |
| [`xframe.gradle`](xframe.gradle) | Connect the host tools to the Android build, stage rewritten resources/assets and check direct frame references |

### Automatic compilation with Gradle


Run `./gradlew :demo:stageXFrameResources` and inspect `demo/build/generated/xframe/`.

| Output | Contents |
| --- | --- |
| `compiled/auto.txt` | Decisions, dimensions, estimated bytes and draw counts |
| `compiled/assets/xframe/` | Packed PNGs and matching binary indices |
| `compiled/candidates.txt` | Source images considered for removal before reference checks |
| `res/` | Staged resources for the Android merger |

The staging task searches Java, Kotlin and XML for direct resource references. It cannot reliably detect resource names constructed at runtime, reflection or references in other modules. Use Both or Lazy for such frames. The original files on disk stay intact.

### Standalone atlas generation

To run the packer separately from Gradle, execute these commands from the repository root with **JDK 8+**. Both JDK 8 and 11 produced identical index files and decoded pixels for the orbit sample. PNG file sizes can vary by JDK.

```sh
mkdir -p build/tool
javac -encoding UTF-8 -d build/tool compiler/*.java
java -Djava.awt.headless=true -cp build/tool Pack demo/src/main/res/drawable/orbit_atlas.xml demo/src/main/res/drawable-nodpi build/packed orbit
```

Copy `orbit_compact.png` and `orbit_compact.idx` together into `app/src/main/assets/`. Load `new AtlasAnimationDrawable.Sheet(context.getAssets(), "orbit_compact")` off the UI thread, check `getFrameCount() > 0` and use `sheet.newDrawable()` per view. The three-argument constructor accepts a target density. To estimate resident pixel memory, count the sheet once and add each player's `getBufferByteCount()`.

The compiler splits transparent areas and can reuse identical rectangles between adjacent frames. Each frame can be drawn independently. Malformed lists, non-positive durations and mismatched sizes can fail explicit atlas builds. Check the XML and source PNGs first. If a sequence exceeds one page, use Lazy or split the animation.

## Testing

The resource test builds a temporary consumer outside this checkout. Set `ANDROID_HOME` to your Android SDK directory; the repository’s local `local.properties` is not copied into that temporary project.

```sh
./gradlew :demo:lintDebug :xframe:lintDebug
python3 tests/verify.py
```

The Python 3 test uses the standard library. It generates PNGs in a temporary consumer, runs Android resource processing, checks all four modes, verifies both Auto outcomes, and checks that shared images survive staging. The packer compares reconstructed pixels with the originals. The test does not launch an emulator or measure GPU time.

## License

Maintained by [soloong · 时光少年](https://github.com/soloong) · [Articles](https://juejin.cn/user/923245500710296/posts)

Original contributions use the [MIT License](LICENSE). See [NOTICE](NOTICE) for retained credits and [Apache-2.0](LICENSES/Apache-2.0.txt) for applicable third-party code.
