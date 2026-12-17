# MathBoard Studio Android 7.10.0 验收记录

本次在 SM-X620 上由 7.9.0 覆盖升级到 7.10.0-lasso-math-smx620（versionCode 800）。保留正式包 com.mathboard.nativeapp 的应用数据。写入和重启测试在独立 debug 包进行，验收后已移除测试包。

## 使用方法

- 选择套索后，可直接切换自由套索和长方形套索。笔迹贴边或穿过选区也会命中。选中函数卡片后点击「编辑函数图像」。
- 重按当前钢笔、铅笔或荧光笔，查看当前画布缩放下的静态笔尖、屏幕像素和试写线条。压感、速度和倾角会改变实际行笔效果。橡皮使用固定屏幕直径，提供 24、52、88、128 px 预设和连续调整。局部擦除按圆与笔迹中心线的交点切分，线帽会影响可见空隙。被局部擦除的几何轮廓会拆成线段。
- 「插入 → Rust 计算绘图」支持最多 6 条以逗号分隔的曲线和手动坐标范围。输入 y=x^2-1, x+1 并点「交点」，得到 (-1, 0)、(2, 3)。可将带标注的图像插入笔记。方程按两边相减绘制，三角函数使用弧度，log 为以 10 为底的对数。
- 计算项目包括求值、多项式展开、一阶和二阶导数、切线、多项式原函数、定积分、零点、交点。可插入结果公式，或把可绘制的结果叠加到图像。交点使用当前选中曲线与下一条，最后一条和第一条配对。
- 多项式展开和原函数支持 32 次以内的输入，系数使用浮点数。定积分、零点和交点采用数值算法，不能保证检出所有高频或紧邻的根。标注随图像保存，修改函数后需重新计算。

## 复验

在 native-app 目录执行以下命令。重编 ARM64 需要 Rust 的 aarch64-linux-android 目标和 Windows Android NDK。仓库已包含生成的原生库。

```powershell
cargo test --locked --manifest-path rust-core/Cargo.toml
./rust-core/build-android.ps1 -Ndk $env:ANDROID_NDK_HOME
.\gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease
adb install -r --no-incremental app/build/outputs/apk/debug/app-debug.apk
adb install -r -t --no-incremental app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.mathboard.nativeapp.debug.test/com.mathboard.nativeapp.MathSmokeRunner
```

- Rust 10 项、Android 本地单元测试 31 项全部通过，包含旧图像 JSON 兼容、标注往返、稀疏直线裁剪、套索、反三角函数求导、重根及渐近线等。
- SM-X620 设备测试通过 ARM64 JNI、曲线采样、公式输出、两种套索、72 px 局部擦除、撤销和重做。使用 ADB 注入笔事件，未实测物理 S Pen 压感与倾角。
- 横屏测试版实际插入包含抛物线和直线的图像卡片，长方形套索选中后重新编辑并叠加导数。测试版冷启动后保留三条曲线和局部擦开的直线。正式版冷启动成功，计算 x^2-2x-3 的导数得到 2*x-2。
- 设备使用 4096 字节内存页。Rust 库 LOAD 对齐为 0x4000。系统对调试包提示 16 KB 兼容性问题，包括 libdigitalink.so 和 libonnxruntime4j_jni.so，整包未在 16 KB 设备上验收。
- 安装包 MathBoard-v7.10.0-smx620-release-signed.apk 通过 v1/v2/v3 签名及 4 KB 对齐检查。本地 dist、共享盘和设备 APK 的 SHA-256 一致。

```text
E7607A8BB75983F121D806FC499E76463159E1AB87A9358790FAF058A270256D
```

本地截图位于 dist/MathBoard-v7.10.0-QA。calculate、graph-select、graph-overlay、reopen、live-pen、pen-large、eraser-panel 和 eraser-large 来自测试版横屏操作。FREE、RECTANGLE、cut、plot0、plot1 以及大写笔型名称的图片来自设备自动化渲染。
