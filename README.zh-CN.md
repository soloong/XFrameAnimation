# XFrameAnimation

[English](README.md) · **简体中文** · [示例应用](demo/src/main/java/io/github/soloong/xframe/demo/DemoActivity.java) · [许可](#许可) · [Maven Central · 0.1.1](https://central.sonatype.com/artifact/io.github.soloong/xframe/0.1.1)

一个面向 Java 和 Kotlin 项目的 Android 序列帧动画库，提供两种互补的优化方式：**LazyAnimationDrawable 通过按需加载控制帧位图内存；AtlasAnimationDrawable 通过播放预编译图集，减少逐帧 PNG 解码。** **compiler** 则在构建机上把原始 `animation-list` 和 PNG 编译成图集及帧索引。两种播放器共用播放与时间接口。

[Lazy 与 Atlas](#lazy-与-atlas区别和用途) · [compiler 的作用](#compiler-的作用) · [运行示例](#运行示例) · [接入项目](#接入项目) · [加载与播放](#加载与播放) · [模式选择](#模式选择) · [图集编译](#图集编译) · [测试](#测试)

## Android 版本兼容

**运行库支持 Android 4.4 / API 19 及以上版本**，Lazy 和 Atlas 两种播放器均包含在兼容范围内。

| 组件 | 版本要求 |
| --- | --- |
| `xframe` AAR / 运行库 | Android 4.4 / API 19+ |
| Demo APK | Android 7.0 / API 24+ |
| 图集 compiler | 独立运行需要 JDK 8+，Demo 的 Gradle 使用 JDK 11 |

Demo 的最低版本独立于库本身。Android 4.4 项目可直接接入 AAR；请使用 **v0.1.1 及以上版本**，最初的 v0.1.0 AAR 打包时设置了 minSdk 24。XML 加载在 API 19–20 使用旧版接口，在 API 21+ 使用带 Theme 的接口。

## 先看效果，直接体验

![Demo 源素材预览：16帧旋转光点](docs/images/orbit.gif)

Demo 源素材预览：16帧，每帧60毫秒。安装 Demo 可切换 Lazy、Atlas、Both、Auto，查看实际采用的播放器。

**[下载 Demo APK](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.1/xframe-demo-v0.1.1.apk)** · **[下载 AAR](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.1/xframe-v0.1.1.aar)** · [v0.1.1 Release](https://github.com/soloong/XFrameAnimation/releases/tag/v0.1.1)

Demo 要求 Android 7.0（API 24）及以上。接入方法见下方示例，也可直接从源码构建。

## 这个库解决什么问题

当美术已经交付一组 PNG 序列帧时，可以继续使用熟悉的 `animation-list`，按业务需要选择优化方式：

- **帧多、图片大，想控制内存：** Lazy 按需解码，预读并复用 Bitmap，不必把全部帧一次性常驻。
- **动画频繁播放，想减少反复解码：** Atlas 在播放前准备图集，运行时根据索引绘制区域。
- **素材透明区域多、重复内容多：** compiler 在构建阶段裁剪、分区和共享像素，减少打包像素。
- **不同动画适合不同策略：** Auto 综合图集大小、解码压力、内存和绘制次数决定采用 Lazy 还是 Atlas。

### 一个可复现的编译结果

同一组16张256×256 PNG，原文件合计 **41,593字节**；使用 JDK 11 生成的图集 PNG 与索引合计 **19,153字节**，编码文件体积减少 **54.0%**。

这组素材的 Atlas 每帧平均需要绘制10个区域，超出 Auto 的绘制预算，因此 Auto 选择 Lazy。它说明 compiler 同时考虑打包收益与播放成本。[原始数据、报告和复现命令](docs/compiler-example.md)。这里比较的是源 PNG 与图集/索引文件，不是整个 APK 的缩减比例。

### Android 12 模拟器播放实测

这组素材上，Lazy 和 Atlas 的进程内存增量都低于系统播放器。Atlas 最接近每秒切换 16.67 帧的目标，CPU 开销也最高。orbit 图集平均每帧要绘制 10 个区域，建议用自己的素材在目标设备上复测后再选播放器。

| 播放器 | 加载耗时（ms） | 每秒切换帧数 | CPU（ms/s） | PSS 增量（KiB，括号内为范围） |
| --- | ---: | ---: | ---: | ---: |
| `AnimationDrawable` | 13.71 | 15.00 | 85.4 | 3,364 (3,323–3,368) |
| `LazyAnimationDrawable` | 4.06 | 15.00 | 106.0 | 1,406 (1,318–1,490) |
| `AtlasAnimationDrawable` | 3.81 | 16.60 | 153.6 | 1,400 (1,383–1,437) |

用进程 CPU 用时除以换帧次数，每次换帧平均约为 **系统 5.69 ms、Lazy 7.07 ms、Atlas 9.25 ms**。系统复用预加载的帧，Lazy 在播放时解码，Atlas 每帧绘制多个区域，后两者都可能增加开销。SwiftShader 也使用 CPU，真机 GPU 渲染时的差距仍需实测。

**测试环境**　API 31 ARM64 模拟器，SwiftShader 渲染，Debug 版 Demo。一个 256×256 像素的 ImageView 循环播放同一组 16 帧 orbit 素材，每帧 60 ms。系统播放器和 Lazy 读取原始帧列表，Atlas 使用对应的编译产物。共测三轮，每轮轮换顺序，每次启动新进程，各列取中位数。

**指标说明**　加载耗时只统计同步创建 Drawable 的时间。Lazy 会推迟解码，因此这项数据无法反映首帧上屏时间。预热 2 秒后，在 5 秒内统计 ImageView 绘制时帧索引变化的次数和进程 CPU 用时，不含屏幕实际刷新率和 GPU 耗时。PSS 增量取播放采样结束时与加载前空视图的进程 PSS 之差，包含按比例分摊的共享内存，多次测量会有波动。

<details>
<summary>用 JDK 11、adb 和 Python 3 复测</summary>

保持设备解锁，将 SERIAL 换成 `adb devices` 中的设备序列号。[测试脚本](scripts/benchmark.py) 会在每次采样前强制停止 Demo，并输出每轮数据和中位数。

```sh
./gradlew :demo:assembleDebug
adb -s SERIAL install -r demo/build/outputs/apk/debug/demo-debug.apk
python3 scripts/benchmark.py SERIAL
```

</details>

### 如何选择 Atlas 分块策略

在 `<animation-list>` 的 `xframe:precompile="atlas"`、`"both"` 或 `"auto"` 旁加上 `xframe:xframeStrategy="balanced"`。请使用更新后的 [compiler](compiler) 和 [Gradle 脚本](xframe.gradle)。编译器会在资源合并前移除这个构建期属性，索引格式兼容 0.1.1 运行库。单独运行 `Pack` 时，把策略名加在输出名称后面即可。

- **memory**（默认）沿用原算法，每帧最多 12 块。
- **balanced** 每帧最多 4 块，优先保留节省像素较多的切分。
- **performance** 每个可见帧只保留一个裁剪矩形。矩形可能包含更多透明像素，图集也可能超过 2048×2048 的单页限制。Auto 仍会执行原有的选择规则。

**Atlas 专项复测**　变化百分比均以同组的 `memory` 为基准。降低绘制次数增加了图集内存，进程 CPU 用时没有稳定下降。画面元素分散时建议先用默认策略。

| 尺寸 × 帧数 | 策略 | 每帧绘制次数 | 图集 KiB | 每秒换帧 | CPU ms/s（变化） | PSS 增量 KiB（变化） |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 256×256 × 16 | memory | 10 | 449 | 16.60 | 146.2 | 848 |
| 256×256 × 16 | balanced | 4 | 1139 | 16.60 | 152.6 (+4.4%) | 1597 (+88.3%) |
| 256×256 × 16 | performance | 1 | 1997 | 16.59 | 159.5 (+9.1%) | 2225 (+162.4%) |
| 384×384 × 24 | memory | 6 | 380 | 16.60 | 148.2 | 792 |
| 384×384 × 24 | balanced | 4 | 719 | 16.59 | 143.5 (-3.1%) | 1113 (+40.5%) |
| 384×384 × 24 | performance | 1 | 2284 | 16.60 | 155.5 (+5.0%) | 1844 (+132.8%) |
| 512×512 × 32 | memory | 6 | 867 | 16.59 | 153.1 | 1279 |
| 512×512 × 32 | balanced | 4 | 1677 | 16.60 | 153.6 (+0.3%) | 2007 (+56.9%) |
| 512×512 × 32 | performance | 1 | 5428 | 16.60 | 151.3 (-1.2%) | 3576 (+179.6%) |

[全部 27 次原始数据](docs/atlas-samples.txt)沿用上面的模拟器和采样方法。本轮直接从 assets 读取图集，视图与素材等大。256 像素组使用 orbit，384 和 512 像素组使用 6 个移动变色方块。各组内容和帧数有变化，建议只在组内比较策略。图集内存按解码后的 ARGB 像素计算（宽 × 高 × 4 字节），进程 PSS 单独实测。CPU 小幅差异可能来自测试波动。

<details>
<summary>用 JDK 11 复测三种策略</summary>

```sh
python3 scripts/atlas_fixtures.py
./gradlew :demo:assembleDebug -PatlasBench
adb -s SERIAL install -r demo/build/outputs/apk/debug/demo-debug.apk
python3 scripts/benchmark.py SERIAL --atlas
```

</details>

## Lazy 与 Atlas：区别和用途

XFrameAnimation 包含 **两种运行时播放器** 和 **一套构建时工具**：

| 组件 | 输入 | 职责 | 在哪里运行 |
| --- | --- | --- | --- |
| [`LazyAnimationDrawable`](xframe/src/main/java/io/github/soloong/xframe/animation/LazyAnimationDrawable.java) | 原始 `animation-list` 和独立帧图片 | 按需解码、预读下一帧、缓存有限工作集、复用 Bitmap 存储 | Android 设备 |
| [`AtlasAnimationDrawable`](xframe/src/main/java/io/github/soloong/xframe/animation/AtlasAnimationDrawable.java) | 编译后的图集 PNG 与配套 `.idx` | 根据索引读取帧时长和区域坐标，从已解码图集中绘制各帧 | Android 设备 |
| [`compiler/`](compiler) | 原始帧列表 XML 与 PNG | 裁剪、分区、去重、打包像素，生成图集、索引和资源元数据 | 开发机 / 构建机，打包 APK 之前 |

### LazyAnimationDrawable：保留原始帧，控制运行时内存

**Lazy 的目标是避免一次性解码并持有全部动画帧。** 它读取原始帧列表，在解码线程按需加载图片，预读下一帧，使用有限缓存和可复用 Bitmap 存储完成播放。普通 XML 加载路径也会准备首帧；`fromFixedSize()` 支持先解析帧表，在播放时再解码，并指定目标尺寸。

- **主要收益：** 解码后的图片内存随工作集控制，而非直接累加所有帧。
- **适用场景：** 帧数多、单帧大、低频播放、各帧变化较大，或希望保持原始资源、直接接入的动画。
- **成本：** 缓存未命中时仍需解码图片。Bitmap 复用减少重新分配，但不会消除解码本身。
- **需要 compiler 吗？** 不需要。只接入运行库，保留原始帧 XML 和图片，通过 XFrame 加载即可。

缓存数量不等于全部内存占用，还需计算当前显示帧、正在解码的图片和复用池。Auto 对 Lazy 使用的“五帧”估算是选型策略，不是 Lazy 的固定内存上限。

### AtlasAnimationDrawable：构建时准备像素，播放时查表绘制

**Atlas 的目标是减少播放过程中对独立 PNG 的反复解码。** 加载时读取图集位图及二进制索引，播放时按索引中的矩形区域还原每一帧。索引保留原始画布尺寸、区域位置、帧时长、密度及单次/循环播放设置。

它不只是把完整帧逐张排列到大图：compiler 会裁掉透明边缘、拆分有效区域、去重相同像素块，并尝试让相邻帧复用相同矩形。每帧都有完整的区域映射，绘制某一帧不需要先重放前面的帧。

- **主要收益：** 将逐帧图片解码转成图集区域绘制；静态和重复内容可进一步减少打包像素面积。
- **适用场景：** 高频循环播放、透明区域多、含可复用静态部分、且能落入图集预算的动画特效。
- **成本：** 图集解码后需常驻到引用释放；每帧可能包含多个区域绘制。内容密集、变化大或过长的序列，可能更适合 Lazy。
- **需要 compiler 吗？** 需要提前生成图集 PNG 与配套 `.idx`，可使用 Gradle 集成，也可单独运行工具后将产物放入 assets。

从 **同一个 `Sheet`** 创建的多个播放器共享图集位图与索引，各自管理播放时钟和回调。部分密度适配路径还会创建每播放器独立的重建缓冲，统计位图内存时需加上 `getBufferByteCount()`。

### 怎么选

| 需求 | 建议起点 |
| --- | --- |
| 原来的 XML/PNG 直接接入，不增加构建工具 | Lazy |
| 序列长，帧间可复用内容少 | Lazy |
| 高频播放，希望减少反复解码，且图集能有效压缩内容 | Atlas |
| 先尝试 Atlas，同时保留原始帧供加载失败回退 | Both 模式 |
| 根据打包收益、内存、时长与绘制预算自动选择 | Auto 模式 |

**Both 与 Auto 是资源选型模式，不是另外两种 Drawable。** Both 加载时优先 Atlas，图集不可用时回退 Lazy；Auto 在构建时确定最终表示，播放期间不切换播放器类型。

## compiler 的作用

**播放器负责播放，compiler 负责提前准备播放所需的资源。** 它是运行在开发机上的 Java 图片处理工具链，不是 Android 后台服务、注解处理器，也不负责把 Java/Kotlin 源码编译成字节码。

```mermaid
flowchart LR
    A[原始 animation-list 和 PNG] --> L[设备端 Lazy 播放]
    A --> C[构建时 compiler]
    C --> P[图集 PNG 和二进制索引]
    C --> X[生成的 animation-list 元数据]
    P --> R[设备端 Atlas 播放]
    X --> R
```

Lazy 可以完全不接 compiler。Atlas 需要在打包前生成资源，单独引入运行库 AAR 不会自动生成图集。引入 `xframe.gradle` 后，为 XML 选择 `atlas`、`both` 或 `auto`，即可自动编译并准备生成资源。

虽然名字带 Atlas，**`AtlasAnimationDrawable.Preloader` 实际上是两种播放器共用的异步加载入口**。它通过 `LazyAnimationDrawableInflater` 读取 XML 元数据，再以 `XFrameDrawable` 返回 Lazy 或 Atlas；使用这个 Preloader 不代表一定会采用 Atlas。

## 运行示例

在 Android Studio 打开仓库根目录，Gradle JDK 选择 11，安装 Android SDK Platform 32 和 Build Tools 30.0.3。选择 **demo**，在 Android 7.0（API 24）或更高版本的设备上运行。项目采用 AGP 7.2.2 和 Gradle 7.3.3。播放动画无需账号或网络权限。

```sh
git clone https://github.com/soloong/XFrameAnimation.git
cd XFrameAnimation
./gradlew :demo:assembleDebug :xframe:assembleRelease
./gradlew :demo:installDebug
adb shell am start -n io.github.soloong.xframe.demo/.DemoActivity
```

Windows 使用 `gradlew.bat`。只有最后两条命令需要连接设备。构建产物如下。

- 示例 APK 位于 `demo/build/outputs/apk/debug/demo-debug.apk`。
- 库文件位于 `xframe/build/outputs/aar/xframe-release.aar`。

在 **Lazy、Atlas、Both、Auto** 间切换，比较同一组旋转光点在不同模式下的播放效果。每轮 16 帧，每帧 60 毫秒，单轮共 960 毫秒。画面下方会显示实际采用的播放器。可以停止、重播，也可以在加载过程中更换模式。界面支持简体中文和英文。

示例将四份动画列表打进同一个 APK。Lazy 和 Both 仍需引用原始 PNG，所以不能直接用这个 APK 的大小推断仅使用 Atlas 时的体积变化。

## 接入项目

### Maven Central

`xframe` 0.1.1 支持 API 19 起的设备，包含 Lazy 和 Atlas 两种播放器。请启用 AndroidX。确认 `settings.gradle.kts` 的依赖仓库包含 `google()` 和 `mavenCentral()`，再将依赖添加到应用模块。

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
    implementation("io.github.soloong:xframe:0.1.1")
}
```

直接播放已有帧或预编译图集只需上面的依赖。如需在构建时生成图集，请另外引入 [compiler](compiler) 和 [xframe.gradle](xframe.gradle)。

### 本地模块或 AAR 接入

| 路径 | 用途 |
| --- | --- |
| [xframe](xframe) | Android 运行库、XML 属性、播放器、预加载队列和位图缓存 |
| [compiler](compiler) | 在电脑上运行的图集打包、共享区域分析及逐帧校验工具 |
| [xframe.gradle](xframe.gradle) | 可选的应用端构建脚本，在 Android 合并资源前准备生成目录 |
| [demo](demo) | 独立应用、四组 XML 和原创 PNG 素材 |
| [tests/verify.py](tests/verify.py) | 通过临时 Android 工程和自动生成的帧验证资源处理 |

源码接入时，把 `xframe/`、`LICENSE`、`NOTICE` 和 `LICENSES/` 复制到项目根目录。库会把许可声明放入 AAR。启用 AndroidX，并配置 Google Maven 和 Maven Central。也可以直接把构建好的 AAR 放入 `app/libs/`，用 `implementation files('libs/xframe-release.aar')` 代替下面的模块依赖。

```groovy
// settings.gradle
include ':xframe'

// app/build.gradle
dependencies {
    implementation project(':xframe')
}
```

### 可选的图集编译步骤

如需自动编译图集，将 `compiler/` 和 `xframe.gradle` 复制到项目根目录，在应用模块的 Android 配置之后引入脚本。

```groovy
apply from: rootProject.file('xframe.gradle')
```

脚本以标准的 `src/main/res` 为输入，将主资源目录切换为构建时生成的副本。若使用自定义资源目录或多渠道覆盖，需单独检查合并结果。图集工具使用电脑上的 JDK，不会打入 Android 运行库。

## 加载与播放

在 `app/src/main/res/drawable-nodpi/` 下放两张同尺寸图片 `pulse_0.png`、`pulse_1.png`，在 `app/src/main/res/drawable/pulse.xml` 中写入以下内容。每帧时长的单位为毫秒。

```xml
<animation-list xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:xframe="http://schemas.android.com/apk/res-auto"
    android:oneshot="false"
    xframe:precompile="both">
    <item android:drawable="@drawable/pulse_0" android:duration="80"/>
    <item android:drawable="@drawable/pulse_1" android:duration="120"/>
</animation-list>
```

系统 Drawable 加载器无法识别图集索引，请用 XFrame 加载生成的动画 XML。未启用 Gradle 脚本时，加载器仍按原始帧列表使用 Lazy。

```java
import io.github.soloong.xframe.animation.AtlasAnimationDrawable;
import io.github.soloong.xframe.animation.XFrameDrawable;

// 在 Activity 的 setContentView 之后调用。将 loader 保存为字段，方便解绑时清理。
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

示例中 `preview` 是一个 View，`loader` 是 Activity 持有的 `AtlasAnimationDrawable.Preloader` 字段。主线程调用 `getOrLoad`。命中缓存时直接返回，不再回调。未命中时返回 null，同一 ID 的请求会合并，完成后在主线程回调。加载失败时回调结果可能为 null。如果允许快速切换，请参考示例应用，在回调里检查 ID 仍与当前选择一致。

- 先绑定 Drawable，再调用 `start()`。界面解绑时先 `stop()`，再清除背景并调用 `loader.clear()`，释放缓存引用并忽略过期请求。
- 多个 View 同时播放时，通过 `getConstantState().newDrawable()` 创建独立播放器。图集播放器共享位图和索引，每个实例独立管理时钟和回调。
- 两种播放器都支持 `getFrameCount()`、`getCurrentFrame()`、`getDuration(index)`、`getDuration()` 和 `isOneShot()`。重复帧可以复用像素，每一帧的时长仍单独计算。
- 如需在工作线程同步加载，调用 `LazyAnimationDrawableInflater.getDrawable(resources, R.drawable.pulse, null)`，先判空，再回到主线程绑定和播放。

## 模式选择

| XML 属性值 | 运行时播放器 | 是否需要 compiler | 打包资源 / 选择方式 |
| --- | --- | --- | --- |
| 省略或 `lazy` | `LazyAnimationDrawable` | 不需要 | 原始 XML 和图片，运行时按需解码 |
| `atlas` | `AtlasAnimationDrawable` | 需要 | 生成的 XML、图集 PNG 与索引；图集不可用时返回 null |
| `both` | 优先 Atlas，加载失败回退 Lazy | 需要 | 同时保留原始帧列表/图片与图集资产 |
| `auto` | 构建时确定为 Lazy 或 Atlas | 需要 | 打包选中的表示，通过 `auto.txt` 查看原因 |

表中需要 compiler 的模式描述的是生成资源。未接构建脚本、也未另行生成图集元数据时，原始 XML 即使声明了 `atlas`、`both` 或 `auto`，加载时仍使用 Lazy。

Auto 对每个动画独立判断，播放期间不动态切换。以下为 [Auto.java](compiler/Auto.java) 中的经验阈值。

1. 至少 6 帧，超过 2 个不同的源文件。PNG 应位于同一目录且尺寸一致，总像素不超过 16 × 1024²。
2. 尝试装入最大 2048 × 2048 的单页图集。平均帧时长不超过 125 毫秒，每秒解码压力至少为 25 万源像素。
3. 图集面积不超过所有帧总面积的一半，平均每帧最多绘制 6 块，单帧最多 12 块。
4. Lazy 按 5 张 ARGB_8888 位图估算。图集上限为 3 MiB 和 Lazy 估算值两倍中的较小者。PNG 与索引之和相比去重后的源文件最多增加 384 KiB。

**如何读懂报告**　示例中旋转光点的图集候选平均每帧绘制 10 块，虽然占用像素更少，但超出绘制预算，Auto 因此保留 Lazy。测试用的移动方块则选中 Atlas。以上是构建时的判断，实际性能需要在目标设备上测量。

## 图集编译

### compiler 具体生成什么

构建流程以原始 XML 和 PNG 为输入：

1. 读取帧顺序、时长、密度和单次播放设置，检查 PNG 输入。
2. 裁剪透明边缘，拆分有效区域，寻找帧间可共享的内容。
3. 去重相同像素块，加入过滤所需边距，排入单页图集。
4. 输出图集 PNG 和 `.idx`：每帧记录区域映射与时长。重复像素共用存储，时间轴中的帧仍各自保留。
5. 从图集数据逐帧重建，与规范化后的源像素比较；全透明像素会在编译时归一化。
6. 生成带 `xframeAtlas` 元数据的 XML；Gradle 脚本准备生成资源，并在直接引用检查后移除符合条件的源帧副本。

`.idx` 不是可有可无的附属文件：它描述某一帧使用图集中的哪些区域、画回原始画布的哪里、持续多久。只有 PNG，没有配套索引，Atlas 就不知道如何播放。原始 XML/PNG 仍是可编辑的输入，美术修改帧后重新编译即可。

### 各工具的职责

| 文件 | 职责 |
| --- | --- |
| [`Precompile.java`](compiler/Precompile.java) | 批处理入口：扫描启用编译的 XML，执行打包/Auto 选型，生成替换 XML 与报告 |
| [`Pack.java`](compiler/Pack.java) | 可独立调用的打包入口：加载并检查源帧，准备帧信息，调用紧凑打包 |
| [`Compact.java`](compiler/Compact.java) | 有效区域拆分、像素块去重、图集排布、紧凑 PNG/索引写入及逐帧还原验证 |
| [`Shared.java`](compiler/Shared.java) | 查找相邻帧中像素完全一致的矩形，提出共享区域方案 |
| [`Auto.java`](compiler/Auto.java) | 根据内存、打包收益、时长、绘制次数和包体增长预算，在构建时选择 Lazy 或 Atlas |
| [`xframe.gradle`](xframe.gradle) | 将工具接入 Android 构建，准备生成资源/assets，检查源帧直接引用 |

### 通过 Gradle 自动编译


运行 `./gradlew :demo:stageXFrameResources`，检查 `demo/build/generated/xframe/`。

| 输出 | 说明 |
| --- | --- |
| `compiled/auto.txt` | 模式选择、尺寸、估算内存和绘制次数 |
| `compiled/assets/xframe/` | 配对使用的图集 PNG 和二进制索引 |
| `compiled/candidates.txt` | 进行引用检查前的候选移除清单 |
| `res/` | 交给 Android 资源合并器的生成目录 |

脚本在 Java、Kotlin 和 XML 中检查直接资源引用，无法可靠发现动态拼接、反射或其他模块中的引用。此类图片请保留 Both 或 Lazy。磁盘上的原始文件不会被修改。

### 独立生成图集

独立运行图集打包工具需要 **JDK 8+**。在项目根目录执行以下命令。用 JDK 8 和 11 打包 orbit 示例时，索引文件和解码后的像素完全一致，PNG 文件大小可能随 JDK 版本变化。

```sh
mkdir -p build/tool
javac -encoding UTF-8 -d build/tool compiler/*.java
java -Djava.awt.headless=true -cp build/tool Pack demo/src/main/res/drawable/orbit_atlas.xml demo/src/main/res/drawable-nodpi build/packed orbit
```

将 `orbit_compact.png` 和 `orbit_compact.idx` 一同复制到 `app/src/main/assets/`。在工作线程构造 `new AtlasAnimationDrawable.Sheet(context.getAssets(), "orbit_compact")`，确认 `getFrameCount() > 0`，为每个 View 调用 `sheet.newDrawable()`。三参数构造函数支持传入目标密度。估算位图常驻内存时，共享 Sheet 只统计一次，再加上每个播放器的 `getBufferByteCount()`。

编译器会按透明区域分块，尝试复用相邻帧中像素完全一致的矩形。每帧都可独立绘制，跳帧无需重放前序帧。显式编译图集失败时，先检查 XML、帧时长是否为正数、PNG 尺寸是否一致。超过单页限制时可改用 Lazy 或拆成多个动画。

## 测试

资源测试会在仓库之外创建临时消费者工程。运行前请将 `ANDROID_HOME` 指向 Android SDK 目录；仓库本机的 `local.properties` 不会复制到临时工程。

```sh
./gradlew :demo:lintDebug :xframe:lintDebug
python3 tests/verify.py
```

测试仅使用 Python 3 标准库，在临时 Android 工程中生成 PNG 并运行资源编译，验证四种模式、Auto 的两种选择及共享帧保留。打包器会逐帧比较还原结果和源像素。测试不启动模拟器，也不测量 GPU 耗时。

## 许可

维护者 [soloong · 时光少年](https://github.com/soloong) · [掘金文章](https://juejin.cn/user/923245500710296/posts)

原创部分采用 [MIT 许可](LICENSE)。已有署名详见 [NOTICE](NOTICE)，相关第三方代码保留 [Apache-2.0 许可](LICENSES/Apache-2.0.txt)。
