# 节奏球场 · Rhythm Court

在 PICO 头显里用双手打篮球。从右手连续运球开始，把球斜拍给左手，再双手收球、抬头投篮。球的速度和旋转会延续到下一个动作，出手方向由你的双手决定。

[![节奏球场使用示例，点击查看视频](media/cover.jpg)](media/rhythm-court.mp4)

**[观看 27 秒使用示例](media/rhythm-court.mp4)** · 00:03 捡球 · 00:08 运球 · 00:13 换手 · 00:18 投篮 · 00:23 打板慢放

视频剪自模拟器回放，使用程序生成的手部关节数据。真机练习需要支持手部追踪的 PICO 设备。

## 第一次上场

站直、看向前方再启动应用，初始视点会影响虚拟地面的高度。默认播放双手示范，青色腕带是左手，橙色是右手。点 **进入练习**，允许手部追踪，球会在右前方落下。

| 动作 | 怎么做 | 观察什么 |
| --- | --- | --- |
| 运球 | 等球弹起，伸开手指，掌心向下，在球顶附近顺势下拍 | 先稳定节拍，再改变下挥幅度，比较回弹高度 |
| 体前换手 | 向身体另一侧斜拍，让球落地一次，换另一手接拍 | 接拍成功后，体前换手计数增加 |
| 胯下换手 | 左脚在前、右脚在后，从右前向左后低拍，再反向拍回 | 虚拟小腿采用固定站位，系统不追踪实际腿部 |
| 收球投篮 | 从两侧接住回弹球，举到胸前，向前上方推送、翻腕并同时张开双手 | 青色圆环是预计落点，橙色内环是首次落地位置 |

球停在脚边时，弯腰从上方包住球，缓慢抬手。球跑远了就点 **重新发球**。点 **观看示范** 可以返回演示模式。

## 在本地运行

准备 JDK 21、Android SDK 35、PICO Spatial 开发环境和可用的 adb。项目使用 Spatial BOM 6.3.4，目标设备为 ARM64、API 35 或更高版本。通过 `ANDROID_HOME` 或本地 `local.properties` 的 `sdk.dir` 指定 Android SDK。

```sh
./gradlew :app:assembleDebug
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.example.picodemo/.platform.LaunchActivity
```

连接多台设备时，先设置 `ANDROID_SERIAL`。保留原应用 ID `com.example.picodemo`，方便覆盖安装已有开发版。

### 在模拟器看完整回合

安装后运行下面的命令，应用会重启并自动演示运球、交叉换手、双手收球和投篮，无需手部输入。

```sh
adb shell am start -S -n com.example.picodemo/.platform.LaunchActivity --ez full_replay true
```

将 `full_replay` 换成 `pickup_replay`、`gate_power` 或 `shot_replay`，可以单独看捡球、胯下变力或投篮。更多入口、手势阈值、遮挡处理与碰撞参数见[动作判定与回放](PRACTICE.md)。

## 开发与验证

```sh
./gradlew :app:testDebugUnitTest :gesture-engine:test :app:lintDebug
adb logcat -s Dribble
```

- [球场与交互](app/src/main/java/com/example/picodemo/content/) 中，`Court.kt` 管理场景和面板，`Dribble.kt` 处理手部输入和篮球运动，`Hoop.kt` 与 `BasketNet.kt` 负责篮架碰撞和篮网。
- [手势引擎](gesture-engine/src/main/kotlin/dev/gesture/) 提供手部轨迹和双手手势识别。
- [模型](app/src/main/assets/models/) 已随项目提供。需要重新生成时，在 macOS 上安装 NumPy 和 Pillow，从项目根目录运行 `python3 tools/court.py`。
- [本地依赖](app/libs/) 包含 JBullet 20101010-1 和 vecmath 1.5.2。物理模拟以 240 Hz 更新，参数尚未用实球标定。模拟器回放不能验证头显上的追踪精度和遮挡表现。
