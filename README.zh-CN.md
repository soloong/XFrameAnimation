# XFrameAnimation

[English](README.md) · **简体中文** · [示例应用](demo/src/main/java/io/github/soloong/xframe/demo/DemoActivity.java) · [许可](#许可) · [Maven Central · 0.1.2](https://central.sonatype.com/artifact/io.github.soloong/xframe/0.1.2)

**播放 PNG 序列帧动画，不必把每一帧都解码后留在内存里。** 保留 Android 原有的 `animation-list`，优先用 **Lazy** 按需解码。动画反复播放、可复用像素多时，可以用 **Atlas** 让多个播放器共享一张图集。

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

**[下载 Demo APK](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.2/xframe-demo-v0.1.2.apk)** · **[下载 AAR](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.2/xframe-v0.1.2.aar)** · [v0.1.2 Release](https://github.com/soloong/XFrameAnimation/releases/tag/v0.1.2)

Demo 要求 Android 7.0（API 24）及以上。接入方法见下方示例，也可直接从源码构建。

## 为什么值得用轻微升高的CPU 换更低的内存占用

动画还没开始，页面就可能先卡一下。冷加载时，系统 `AnimationDrawable` 在解析帧列表的过程中可能需要逐张加载并解码 PNG。如果这一步在主线程执行，就会挤占布局、输入响应和绘制的时间。60 Hz 屏幕一次刷新约 **16.7 ms**。下方 Jank 率只统计加载和预热结束后的播放阶段。

把加载移到后台能缓解主线程阻塞，但还要考虑**同时有多少帧留在内存里**。按原尺寸解码为 ARGB_8888，一张 512×512 的图片占 1 MiB，60 张不同的帧就是 **60 MiB**。同一页面同时加载三套不同动画，光像素就可能占 **180 MiB**，还没算页面其他图片和临时分配。即使 PNG 文件很小，也可能耗尽可用内存，引发 `OutOfMemoryError`。这些数字是[解码后的位图内存估算](https://developer.android.com/topic/performance/graphics/load-bitmap)。

**Lazy 把部分解码工作分散到播放期间，给页面的其他资源留出内存。** 它在后台预读后续帧，旧帧退出缓存后还能复用位图存储。原始 orbit 基准中，Lazy 在播放末尾的进程 PSS 增量比系统方案低 **约 58%**。在后续的 CPU 和 Jank 复测中，Lazy 每秒多消耗 **16.8 ms 进程 CPU 时间**。两者换帧速度接近（14.99 对 15.00 次/s），每次观察到换帧的进程 CPU 中位数由 5.52 ms 增至 6.64 ms，多 1.12 ms（约 20%）。素材解码较慢或同时播放多套动画时，仍可能出现换帧延迟和功耗增加。

### Lazy 可以替代 AnimationDrawable 吗？

如果你的用法是把 PNG `animation-list` 显示到 View 上，用 `start()`、`stop()` 控制播放，按 XML 配置每帧时长、单次或循环播放，**Lazy 可以完整覆盖这类需求**。保留 XML 和 PNG，无需设置 `xframe:precompile`，也无需接入 compiler。改用 [XFrame 预加载器](#加载与播放)加载，把返回的 Drawable 绑定到 View，用 `XFrameDrawable` 或 `Animatable` 控制播放。如果布局的 `android:src` 或 `android:background` 直接引用了帧列表，记得移除引用，避免系统先把整套动画加载一遍。

普通 Lazy XML 加载会在调用线程同步准备首帧。使用预加载器可以把这一步也移出主线程。Lazy 是独立类型，依赖 `AnimationDrawable` 强转、通过 `addFrame()` 动态添加任意 Drawable、使用矢量图或状态选择器作帧的代码需要另外适配。对于加载很快、占用很小的动画，继续使用系统播放器也很合适。

### 一个可复现的编译结果

同一组16张256×256 PNG，原文件合计 **41,593字节**；使用 JDK 11 生成的图集 PNG 与索引合计 **19,153字节**，编码文件体积减少 **54.0%**。

这组素材的 Atlas 每帧平均需要绘制10个区域，超出 Auto 的绘制预算，因此 Auto 选择 Lazy。它说明 compiler 同时考虑打包收益与播放成本。[原始数据、报告和复现命令](docs/compiler-example.md)。这里比较的是源 PNG 与图集/索引文件，不是整个 APK 的缩减比例。

### Android 12 模拟器播放实测

**条件**　API 31 ARM64 模拟器，60 Hz，SwiftShader 软件渲染。Debug Demo 只播放一个 256×256 px 的 ImageView，素材是 16 帧 orbit，每帧指定 60 ms。系统和 Lazy 播放原始帧，Atlas 播放等价图集，平均每帧绘制 10 个区域。每种播放器各启动 3 次新进程，每轮轮换顺序。[逐轮原始数据](docs/playback-benchmark.tsv)。

#### CPU 用时

| 播放器 | 同步加载（ms） | 播放窗口实际经过时间（ms） | 窗口内进程 CPU 总量（ms） | 进程 CPU（ms/s） | 每次观察到换帧的进程 CPU（ms） |
| --- | ---: | ---: | ---: | ---: | ---: |
| `AnimationDrawable` | 6.75 | 5002 | 414 | 82.8 | 5.52 |
| `LazyAnimationDrawable` | 3.50 | 5001 | 498 | 99.6 | 6.64 |
| `AtlasAnimationDrawable` | 4.27 | 5002 | 699 | 139.7 | 8.42 |

- **窗口内 CPU**：播放预热 **2 秒**后，读取约 **5 秒**窗口两端的 `Process.getElapsedCpuTime()` 并求差。它累计应用各线程实际占用 CPU 的时间，含预读和解码，不含加载、预热、GPU 耗时及应用进程以外的开销。除以实际经过时间秒数得到 **CPU ms/s**，例如 100 ms/s 约相当于占用一个满载核心的 10%。
- **单帧 CPU**：表中是「每次换帧摊销 CPU」，即整进程 CPU 总量除以 `ImageView.onDraw()` 观察到的动画帧索引变化次数。例如 Lazy 第 2 轮在 5.002 秒里用了 498 ms CPU、换帧 75 次，折合每秒 99.6 ms CPU、每次换帧 6.64 ms CPU。它不提供某一帧的绘制耗时、主线程用时或是否超出显示期限。

同步加载只量 Drawable 创建用时。Lazy 可以延后解码，因此这一列没有首帧上屏时间。CPU 表为三轮中位数。

#### 整段播放的进程内存

这里统计整个应用进程的 PSS，包含按比例计入的共享内存。每项都减去本轮加载前的空视图 PSS。原始基准列保留 orbit 的播放末尾快照，复测列来自新增的连续采样。环境、素材和播放配置与上面的 orbit 测试相同，每种播放器另跑三次新进程。PSS 采样与 CPU、Jank 分开运行，避免周期性读内存影响那两项指标。[九轮内存原始采样](docs/playback-memory.tsv)。

| 播放器 | 原始基准播放末尾 PSS 增量（KiB，括号为范围） | 复测加载后 PSS 增量（KiB） | 复测稳定播放段（2–7 秒）PSS 增量（KiB） | 复测播放 0–7 秒采样峰值增量（KiB，括号为范围） |
| --- | ---: | ---: | ---: | ---: |
| `AnimationDrawable` | 3,364 (3,323–3,368) | 2,567 | 2,859 | 2,975 (2,958–3,044) |
| `LazyAnimationDrawable` | 1,406 (1,318–1,490) | 429 | 1,444 | 1,490 (1,475–1,682) |
| `AtlasAnimationDrawable` | 1,400 (1,383–1,437) | 624 | 927 | 1,019 (1,004–1,068) |

Drawable 创建并绑定到视图后先采一次，再从开始播放起每 500 ms 采一次，持续约 7 秒。每列取三轮中位数。稳定播放段先取每轮 2 秒起的样本中位数；采样峰值先取每轮播放期间的最大值。500 ms 内的短暂尖峰可能漏采，表中没有同步加载过程的峰值，也不覆盖应用进程外的开销。

做位图内存预算要合计**同时存活的位图**，包括常驻帧、当前显示帧、预读与解码缓冲，以及复用池，共享的存储只计一次。单张 256×256 ARGB_8888 帧的像素是 256 KiB；16 张不同的解码帧同时驻留就是 4 MiB。Atlas 则持有约 449 KiB 的共享 orbit 图集，部分密度适配还要加每个播放器的重建缓冲。这些数是像素预算，上表量的是整个应用进程在一段播放中的内存。

#### 动画换帧和窗口 Jank

| 播放器 | 每秒观察到的动画换帧 | 超期窗口帧 / 有效窗口帧 | 窗口 Jank 率 |
| --- | ---: | ---: | ---: |
| `AnimationDrawable` | 14.99 | 4/225 | 1.78% |
| `LazyAnimationDrawable` | 15.00 | 1/225 | 0.44% |
| `AtlasAnimationDrawable` | 16.59 | 3/344 | 0.87% |

素材目标是 **16.67 次动画换帧/s**，屏幕刷新率是 **60 Hz**。Jank 的分母为目标 VSync 落在采样窗口内、具备有效 deadline 的应用窗口帧，排除首次绘制。以 `TOTAL_DURATION >= DEADLINE` 判为超期。表中 Jank 率用三轮的超期帧数之和除以有效帧数之和；本次监听器未报告丢失回调。Android 12 以下、没有有效 deadline 或出现采样回调缺失时，脚本输出 `NA`。[Android FrameMetrics 指标定义](https://developer.android.com/reference/android/view/FrameMetrics)。

这里的 Jank 衡量应用窗口是否超期。动画可能在窗口按时完成的情况下仍延后换帧或跳过素材帧。这组软件渲染模拟器数据只代表 orbit；对外报告性能时应按同一方法在目标真机上复测。

<details>
<summary>用 JDK 11、adb 和 Python 3 复测</summary>

保持设备解锁，将 SERIAL 换成 `adb devices` 中的设备序列号。[测试脚本](scripts/benchmark.py) 会在每次采样前强制停止 Demo，并输出每轮数据和中位数。

```sh
./gradlew :demo:assembleDebug
adb -s SERIAL install -r demo/build/outputs/apk/debug/demo-debug.apk
python3 scripts/benchmark.py SERIAL
python3 scripts/benchmark.py SERIAL --memory
```

</details>

## Lazy 与 Atlas：区别和用途

XFrameAnimation 包含 **两种运行时播放器**、**一个共享播放控制器**和**一套构建时工具**：

| 组件 | 输入 | 职责 | 在哪里运行 |
| --- | --- | --- | --- |
| [`LazyAnimationDrawable`](xframe/src/main/java/io/github/soloong/xframe/animation/LazyAnimationDrawable.java) | 原始 `animation-list` 和独立帧图片 | 按需解码、预读下一帧、缓存有限工作集、复用 Bitmap 存储 | Android 设备 |
| [`AtlasAnimationDrawable`](xframe/src/main/java/io/github/soloong/xframe/animation/AtlasAnimationDrawable.java) | 编译后的图集 PNG 与配套 `.idx` | 根据索引读取帧时长和区域坐标，从已解码图集中绘制各帧 | Android 设备 |
| [`MirrorFrameAnimation`](xframe/src/main/java/io/github/soloong/xframe/animation/MirrorFrameAnimation.java) | Lazy 或系统 `AnimationDrawable` | 多个 View 共用同一个播放器和播放时钟，显示同一当前帧 | Android 设备 |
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

### MirrorFrameAnimation 同频共帧

当同一套帧动画要在页面的多个位置一起播放，例如左右两侧的同款特效，可以用 [`MirrorFrameAnimation`](xframe/src/main/java/io/github/soloong/xframe/animation/MirrorFrameAnimation.java)。控制器借助 `Choreographer` 调度同一个播放器，并把帧刷新通知发给各个 View。每个 View 各自绘制同一当前帧。

例如聊天列表里多条消息使用同一张动态头像，可以由一个播放器推进帧序和解码。每个 View 用自己的 Drawable 包装，根据自己的尺寸、缩放、透明度和方向绘制同一帧。下文的翻转只是个独立的显示选项。[原文《Android 同频共帧动画效果》](https://juejin.cn/post/7325629654328967220)。

<img src="docs/images/mirror-demo.gif" width="480" alt="同一动效在左侧大尺寸 ImageView 和右侧小尺寸 View 背景中同向同步播放">

[安装 Demo APK](https://github.com/soloong/XFrameAnimation/releases/download/v0.1.2/xframe-demo-v0.1.2.apk)后，点击 **打开 Mirror 演示**。左侧是 128 dp 的 ImageView，右侧是 72 dp 的 View 背景。两处默认同向，在同一时间显示同一帧。翻转和半透明开关都只影响右侧的小 View。

在 UI 线程把两个 View 绑定到同一个控制器。`R.drawable.pulse` 使用普通的 PNG `animation-list`，将 `mirror` 保存在页面字段中。

```java
import android.graphics.Matrix;
import io.github.soloong.xframe.animation.MirrorFrameAnimation;

mirror = new MirrorFrameAnimation(getResources(), R.drawable.pulse,
        true, 256, 256);
mirror.syncDrawable(bannerPreview, Matrix.ScaleToFit.CENTER);
mirror.syncDrawable(statusBadge, Matrix.ScaleToFit.CENTER);
mirror.start();
```

构造函数的布尔值 `true` 选择 Lazy，`false` 选择系统 `AnimationDrawable`。宽高是源 Drawable 的像素边界。双参数的 `syncDrawable` 保留原方向。对同一个 View 再调用时，只更新缩放和翻转，保留原有包装、透明度与滤镜。若需要翻转小 View，可用 `syncDrawable(statusBadge, Matrix.ScaleToFit.CENTER, true)`。移除单个 View 时用 `unsyncDrawable(view)`，其他 View 会继续播放。离开页面时调用 `stop()` 并解除绑定。

控制器支持 Lazy 和系统 `AnimationDrawable`。如果多个 View 要在不同时间开始播放 Atlas，可从同一个 `Sheet` 创建独立播放器来共享图集。

### 怎么选

| 需求 | 建议起点 |
| --- | --- |
| 小动画，加载快、内存充裕、播放次数少 | 系统 AnimationDrawable |
| 保留原来的 XML/PNG、同屏多种不同特效，或不想增加构建工具 | Lazy |
| 序列长，帧间可复用内容少 | Lazy |
| 高频循环，透明或重复区域多，打包后每帧绘制区域少 | Atlas |
| 多个 View 同步显示同一个源动画 | MirrorFrameAnimation |
| 多个 View 各自播放同一种紧凑特效 | 用同一个 `Sheet` 创建多个 Atlas 播放器 |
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

`xframe` 0.1.2 支持 API 19 及以上版本，包含 Lazy、Atlas，以及通过 `MirrorFrameAnimation` 实现的多 View 同频共帧。请启用 AndroidX。确认 `settings.gradle.kts` 的依赖仓库包含 `google()` 和 `mavenCentral()`，再将依赖添加到应用模块。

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
