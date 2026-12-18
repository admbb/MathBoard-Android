# MathBoard Android

7.16.0-notebook-smx620 · versionCode 836 · Android 10+ · arm64-v8a

适配 Samsung Galaxy Tab S10 FE+（SM-X620）的数学教学笔记工作台。支持无限画布和 A4 分页、PDF 底图、图片资料、离线作图与课堂演示。90 Hz 是目标设备的刷新率，实际帧率需在目标平板测量。

## 工作台

- S Pen 书写支持压感、铅笔倾角、悬停、橡皮和套索。每个画布使用独立 RenderNode 记录已提交的页面，活动笔迹和手柄单独绘制。无限画布的网格随视口更新。软件 Canvas、PDF 和 PNG 使用直接绘制路径。
- 双栏对照支持独立翻页、选本、交换、参考锁和跨栏复制。同本共享一个 NotebookDoc。SavedStateHandle 记录上次活动笔记、页面、两栏及锁态，进程恢复时从本地笔记重新加载。
- .ggb 卡片按文件内容寻址，预览和源文件随 .mathnote 备份。单例离线 GeoGebra 5.4.938.0 使用 zh-CN，保留 en 兜底。原生动态几何提供二次函数、正弦函数、圆周角和抛物线四个模板。
- Rust 核心负责笔迹平滑、公式转换、函数采样及微积分。ONNX 提供本地公式识别。在线 AI 与 Orca 局域网端到端加密会话按配置启用。
- 外接演示屏独立渲染，可冻结、黑屏，在对照模式下输出右栏板书。系统整屏镜像会显示讲师界面，展示私有材料前请确认输出模式。

## 代码结构

Kotlin 根目录为 native-app/app/src/main/java/com/mathboard/nativeapp。

~~~mermaid
flowchart TD
  UI[MainActivity + Compose] --> VM[WorkspaceViewModel]
  VM --> DOC[NotebookDoc / SplitCompareState]
  DOC --> A[每栏 MathBoardCanvasView]
  A --> B[StaticPageCache + 活动笔迹]
  DOC --> W[NotebookWrites]
  W --> R[NotebookRepository / NotebookIndex / GgbFileStore]
  UI --> S[SettingsRepository / SecurePreferences]
  A --> P[Studio 外接演示屏]
  UI --> G[GeoGebraSidebarController]
  A --> JNI[RustMathCore JNI]
~~~

| 位置 | 职责 |
|---|---|
| canvas、model、storage | 页面显示列表、选区、数据模型、原子保存与备份 |
| CompareWorkspace、CanvasTools、NotebookActions、DocumentTransfer | 双栏、工具偏好、笔记操作、文件导入导出 |
| GeoGebraActions、MediaActions、RecognitionActions、SelectionActions | 卡片、媒体、识别与选区命令 |
| ui/gemini、feature/reference、feature/presentation | 工作台、参考资料及演示 |
| network、geo、rust | 网络客户端、离线作图桥接和 JNI 接口 |
| native-app/rust-core | Rust 源码、构建脚本及测试 |
| native-app/app/src/main/assets/geogebra | 离线运行时和宿主页 |

## 构建

使用 JDK 17、Android SDK 36、Build Tools 35.0.0、Gradle Wrapper 8.11.1。配置 JAVA_HOME、ANDROID_HOME。仓库包含 ARM64 动态库，修改 Rust 后需用 Rust stable 和 NDK r27c 重新编译。ANDROID_NDK_HOME 指向包含 toolchains 目录的 NDK 根目录。以下命令从仓库根目录开始。

Windows PowerShell

~~~powershell
Set-Location native-app
rustup target add aarch64-linux-android
cargo test --locked --manifest-path rust-core/Cargo.toml
./rust-core/build-android.ps1 -Ndk $env:ANDROID_NDK_HOME
./gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease
~~~

macOS / Linux

~~~bash
cd native-app
rustup target add aarch64-linux-android
cargo test --locked --manifest-path rust-core/Cargo.toml
./rust-core/build-android.sh "$ANDROID_NDK_HOME"
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease
~~~

两个脚本使用 Android API 29 并检查 Rust 库所有 LOAD 段的 16 KB 对齐。其他第三方库需单独核查。GitHub Actions 在 main 推送及 PR 上并行执行 Rust 与 Android 构建测试，Android 任务打包已提交的 .so。

## 安装、验证和签名

调试包使用独立的 com.mathboard.nativeapp.debug，避免向正式笔记目录写入测试数据。在 native-app 目录执行以下命令。

~~~text
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.mathboard.nativeapp.debug.test/com.mathboard.nativeapp.MathSmokeRunner
~~~

Release 产物位于 app/build/outputs/apk/release。将 SDK 的 build-tools/35.0.0 加入 PATH，在该目录运行以下命令。Windows 可使用 zipalign.exe 和 apksigner.bat。用实际签名库路径替换占位文件名，密码通过交互输入。覆盖升级前需与已安装版本核对签名证书，切勿卸载正式版代替升级。

~~~text
zipalign -P 16 -f 4 app-release-unsigned.apk aligned.apk
apksigner sign --ks /path/to/original.jks --out MathBoard.apk aligned.apk
apksigner verify --verbose --print-certs MathBoard.apk
~~~

## 保存与网络

写入队列按笔记防抖 800 ms，切后台把待写快照入队，前台等待队列最多 3 秒。超时后写入仍会继续。进程被强杀前尚未提交的修改仍有丢失风险。请定期导出 .mathnote 并另存原始视频和 PDF。

Orca 升级时先将配对配置提交到 Keystore 支持的加密偏好，再清理旧键。网络策略默认拒绝明文流量，仅放行 localhost、127.0.0.1、192.168.100.82、local 和 ts.net 及这两个后缀的子域。其他直连 IP 需在 app/src/main/res/xml/network_security_config.xml 中显式加入后重新构建。云端与同步服务使用 HTTPS。不要提交签名库、配对码、API 密钥或课堂笔记。

详见 [版本记录](CHANGELOG.md)。
