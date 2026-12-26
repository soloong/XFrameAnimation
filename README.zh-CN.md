# XFrameAnimation

[English](README.md) · **简体中文** · [示例应用](demo/src/main/java/io/github/soloong/xframe/demo/DemoActivity.java) · [许可](#许可)

一个面向 Java 和 Kotlin 项目的 Android 序列帧动画库。沿用 Android 的 `animation-list` 描述帧顺序和时长。可以按需解码单张图片，也可以在构建时对 PNG 裁剪、分区、去重并装入一张图集。两种播放器使用相同的播放与时间接口。

[运行示例](#运行示例) · [接入项目](#接入项目) · [加载与播放](#加载与播放) · [模式选择](#模式选择) · [图集编译](#图集编译) · [测试](#测试)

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

如需自动编译图集，再将 `compiler/` 和 `xframe.gradle` 复制到项目根目录，在应用模块的 Android 配置之后引入脚本。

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

| XML 属性值 | 打包内容 | 运行方式 |
| --- | --- | --- |
| 省略或 `lazy` | 原始 XML 和图片 | 按需解码，适合长序列或低频播放 |
| `atlas` | 改写后的 XML、图集 PNG 和索引 | 按分区绘制，图集缺失或无法使用时返回 null |
| `both` | 原始帧列表、图片及图集 | 优先 Atlas，失败后回退 Lazy，适合迁移验证 |
| `auto` | 编译时选中的一套资源 | 根据编译报告检查选择原因 |

Auto 对每个动画独立判断，播放期间不动态切换。以下为 [Auto.java](compiler/Auto.java) 中的经验阈值。

1. 至少 6 帧，超过 2 个不同的源文件。PNG 应位于同一目录且尺寸一致，总像素不超过 16 × 1024²。
2. 尝试装入最大 2048 × 2048 的单页图集。平均帧时长不超过 125 毫秒，每秒解码压力至少为 25 万源像素。
3. 图集面积不超过所有帧总面积的一半，平均每帧最多绘制 6 块，单帧最多 12 块。
4. Lazy 按 5 张 ARGB_8888 位图估算。图集上限为 3 MiB 和 Lazy 估算值两倍中的较小者。PNG 与索引之和相比去重后的源文件最多增加 384 KiB。

**如何读懂报告**　示例中旋转光点的图集候选平均每帧绘制 10 块，虽然占用像素更少，但超出绘制预算，Auto 因此保留 Lazy。测试用的移动方块则选中 Atlas。以上是构建时的判断，实际性能需要在目标设备上测量。

## 图集编译

运行 `./gradlew :demo:stageXFrameResources`，检查 `demo/build/generated/xframe/`。

| 输出 | 说明 |
| --- | --- |
| `compiled/auto.txt` | 模式选择、尺寸、估算内存和绘制次数 |
| `compiled/assets/xframe/` | 配对使用的图集 PNG 和二进制索引 |
| `compiled/candidates.txt` | 进行引用检查前的候选移除清单 |
| `res/` | 交给 Android 资源合并器的生成目录 |

脚本在 Java、Kotlin 和 XML 中检查直接资源引用，无法可靠发现动态拼接、反射或其他模块中的引用。此类图片请保留 Both 或 Lazy。磁盘上的原始文件不会被修改。

如需单独运行图集打包工具，在项目根目录使用 JDK 11 执行以下命令。

```sh
mkdir -p build/tool
javac -encoding UTF-8 -d build/tool compiler/*.java
java -Djava.awt.headless=true -cp build/tool Pack demo/src/main/res/drawable/orbit_atlas.xml demo/src/main/res/drawable-nodpi build/packed orbit
```

将 `orbit_compact.png` 和 `orbit_compact.idx` 一同复制到 `app/src/main/assets/`。在工作线程构造 `new AtlasAnimationDrawable.Sheet(context.getAssets(), "orbit_compact")`，确认 `getFrameCount() > 0`，为每个 View 调用 `sheet.newDrawable()`。三参数构造函数支持传入目标密度。估算位图常驻内存时，共享 Sheet 只统计一次，再加上每个播放器的 `getBufferByteCount()`。

编译器会按透明区域分块，尝试复用相邻帧中像素完全一致的矩形。每帧都可独立绘制，跳帧无需重放前序帧。显式编译图集失败时，先检查 XML、帧时长是否为正数、PNG 尺寸是否一致。超过单页限制时可改用 Lazy 或拆成多个动画。

## 测试

```sh
./gradlew :demo:lintDebug :xframe:lintDebug
python3 tests/verify.py
```

测试仅使用 Python 3 标准库，在临时 Android 工程中生成 PNG 并运行资源编译，验证四种模式、Auto 的两种选择及共享帧保留。打包器会逐帧比较还原结果和源像素。测试不启动模拟器，也不测量 GPU 耗时。

## 许可

维护者 [soloong · 时光少年](https://github.com/soloong) · [掘金文章](https://juejin.cn/user/923245500710296/posts)

原创部分采用 [MIT 许可](LICENSE)。已有署名详见 [NOTICE](NOTICE)，相关第三方代码保留 [Apache-2.0 许可](LICENSES/Apache-2.0.txt)。
