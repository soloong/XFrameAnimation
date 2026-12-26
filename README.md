# XFrameAnimation

**English** · [简体中文](README.zh-CN.md) · [Demo](demo/src/main/java/io/github/soloong/xframe/demo/DemoActivity.java) · [License](#license)

A small Android frame animation library for Java and Kotlin apps. Keep an Android `animation-list` as the source of truth. Decode frames as needed, or let a build-time compiler crop and pack PNGs into a single atlas. Both players expose the same timing API.

[Run the demo](#run-the-demo) · [Integration](#integration) · [Playback](#playback) · [Choosing a mode](#choosing-a-mode) · [Compiler](#compiler) · [Testing](#testing)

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

For automatic compilation, also copy `compiler/` and `xframe.gradle` to the root and apply the script **after** configuring the Android application module.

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
- For simultaneous views, create separate players from `getConstantState().newDrawable()`. A shared atlas sheet owns the bitmap and frame index. Each player owns its clock and callback.
- Read `getFrameCount()`, `getCurrentFrame()`, `getDuration(index)`, `getDuration()` and `isOneShot()` on either player. Repeated images retain their individual durations.
- For a synchronous load on a worker thread, use `LazyAnimationDrawableInflater.getDrawable(resources, R.drawable.pulse, null)`. Check the result before posting it to the UI thread.

## Choosing a mode

| XML value | Packaged resources | Behavior |
| --- | --- | --- |
| omitted or `lazy` | Original XML and images | Decode on demand. Useful for long or infrequent animations. |
| `atlas` | Rewritten XML, atlas PNG and index | Read packed regions. A missing or unusable atlas returns null. |
| `both` | Original items plus atlas and index | Try Atlas first, then fall back to Lazy. Useful during migration. |
| `auto` | The representation chosen at build time | Inspect the report to see why each animation used Lazy or Atlas. |

Auto evaluates each list independently. It does not switch players during playback. The thresholds in [Auto.java](compiler/Auto.java) are heuristics.

1. Require at least six frames, more than two unique files, a single PNG directory, matching dimensions and at most 16 × 1024² total source pixels.
2. Try a single page up to 2048 × 2048. Require an average frame duration of at most 125 ms and at least 250,000 source pixels per second.
3. The atlas may occupy up to half the combined frame area. Allow at most six draws per frame on average and twelve for any frame.
4. Estimate Lazy memory as five ARGB_8888 frames. Limit the atlas to 3 MiB and twice that Lazy estimate. Encoded PNG and index growth must stay within 384 KiB relative to the unique source files.

**Example.** The demo produces an atlas candidate with ten draws per frame on average. Auto keeps Lazy because the draw budget is exceeded, even though the packed pixels use less space. The test fixture uses small moving squares and selects Atlas. These are build results, not device performance benchmarks.

## Compiler

Run `./gradlew :demo:stageXFrameResources` and inspect `demo/build/generated/xframe/`.

| Output | Contents |
| --- | --- |
| `compiled/auto.txt` | Decisions, dimensions, estimated bytes and draw counts |
| `compiled/assets/xframe/` | Packed PNGs and matching binary indices |
| `compiled/candidates.txt` | Source images considered for removal before reference checks |
| `res/` | Staged resources for the Android merger |

The staging task searches Java, Kotlin and XML for direct resource references. It cannot reliably detect resource names constructed at runtime, reflection or references in other modules. Use Both or Lazy for such frames. The original files on disk stay intact.

To run the packer separately from Gradle, execute these commands from the repository root with JDK 11.

```sh
mkdir -p build/tool
javac -encoding UTF-8 -d build/tool compiler/*.java
java -Djava.awt.headless=true -cp build/tool Pack demo/src/main/res/drawable/orbit_atlas.xml demo/src/main/res/drawable-nodpi build/packed orbit
```

Copy `orbit_compact.png` and `orbit_compact.idx` together into `app/src/main/assets/`. Load `new AtlasAnimationDrawable.Sheet(context.getAssets(), "orbit_compact")` off the UI thread, check `getFrameCount() > 0` and use `sheet.newDrawable()` per view. The three-argument constructor accepts a target density. To estimate resident pixel memory, count the sheet once and add each player's `getBufferByteCount()`.

The compiler splits transparent areas and can reuse identical rectangles between adjacent frames. Each frame can be drawn independently. Malformed lists, non-positive durations and mismatched sizes can fail explicit atlas builds. Check the XML and source PNGs first. If a sequence exceeds one page, use Lazy or split the animation.

## Testing

```sh
./gradlew :demo:lintDebug :xframe:lintDebug
python3 tests/verify.py
```

The Python 3 test uses the standard library. It generates PNGs in a temporary consumer, runs Android resource processing, checks all four modes, verifies both Auto outcomes, and checks that shared images survive staging. The packer compares reconstructed pixels with the originals. The test does not launch an emulator or measure GPU time.

## License

Maintained by [soloong · 时光少年](https://github.com/soloong) · [Articles](https://juejin.cn/user/923245500710296/posts)

Original contributions use the [MIT License](LICENSE). See [NOTICE](NOTICE) for retained credits and [Apache-2.0](LICENSES/Apache-2.0.txt) for applicable third-party code.
