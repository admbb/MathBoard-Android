# MathBoard Android

7.19.0-notebook-smx620 · versionCode 841 · Android 10+ · arm64-v8a

应用启动时检查 GitHub 正式版更新。可在「更多 → 设置 → 应用更新」下载并校验更新包，再通过系统安装界面确认安装。更新包使用新签名，首次从旧签名版本迁移前请备份笔记。

适配 Samsung Galaxy Tab S10 FE+（SM-X620）的数学教学笔记工作台。支持无限画布和 A4 分页、PDF 底图、图片资料、离线作图与课堂演示。90 Hz 是目标设备的刷新率，实际帧率需在目标平板测量。

## 7.18.0 · 840

- 新增[局域网协作](collab-server/README.md)、二维码邀请、浏览器批注、可选加密、翻页跟随与断线增量同步。远端变更会清除本地撤销历史，避免旧快照覆盖协作者内容。
- 笔记、PDF 和图库支持移动浮窗，对照顶栏统一间距。画笔盘改为半透明中心并朝左下角原位收拢。
- 视频卡支持抖音分享文本、短链与作品页链接。通过平台页面播放，受平台访问条件限制。

## 7.17 迁移测试版

目标 API 36。工作台用 WorkspaceEvent 分发操作，WorkspaceViewModel 记录当前文档、活动工具和对照状态。手写笔使用独立前缓冲层，Surface 不可用时回退到画布绘制。

普通配置和凭证分库存储。保留旧版加密偏好读取器。笔记首次保存时保留原始 .legacy.bak，校验新页面后原子发布 meta.json。页面按内容哈希保存，索引不需要解析笔迹。图片、视频封面和 GGB 预览由 mathboard_blobs 保存。新版 .mathnote 内含 media_blobs，旧客户端不能直接读取新版分片及备份。降级前请保留未迁移的原始文件。视频源和外部 PDF 仍需另行备份。

使用 -PisolatedMigration 构建独立 .debug.migration 包。仅在该包的 cache/historical.json 放置历史 JSON 副本后运行 MathSmokeRunner，测试文件不入库。正式升级需先验证目标设备的历史数据与配对。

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
  W --> R[NotebookRepository / PagedStore / MediaBlobStore / GgbFileStore]
  UI --> S[SettingsRepository / SecureCredentialStore]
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

使用 JDK 17、Android SDK 37.2、Build Tools 36.0.0、Gradle Wrapper 9.9.4、AGP 9.5.3、Kotlin 2.5.0。配置 JAVA_HOME、ANDROID_HOME。仓库包含 ARM64 动态库，修改 Rust 后需用 Rust stable 和 NDK r27c 重新编译。ANDROID_NDK_HOME 指向包含 toolchains 目录的 NDK 根目录。以下命令从仓库根目录开始。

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

Release 产物位于 app/build/outputs/apk/release。将 SDK 的 build-tools/36.0.0 加入 PATH，在该目录运行以下命令。Windows 可使用 zipalign.exe 和 apksigner.bat。用实际签名库路径替换占位文件名，密码通过交互输入。覆盖升级前需与已安装版本核对签名证书，切勿卸载正式版代替升级。

~~~text
zipalign -P 16 -f 4 app-release-unsigned.apk aligned.apk
apksigner sign --ks /path/to/original.jks --out MathBoard.apk aligned.apk
apksigner verify --verbose --print-certs MathBoard.apk
~~~

在 native-app 目录用 PowerShell 7 运行 `./verify-apk.ps1 <APK路径>`，同时检查 ZIP 条目和 arm64-v8a ELF 的全部 PT_LOAD 段。签名后请对最终文件再执行一次。

## 保存与网络

写入队列按笔记防抖 800 ms，切后台把待写快照入队，前台等待队列最多 3 秒。超时后写入仍会继续。进程被强杀前尚未提交的修改仍有丢失风险。请定期导出 .mathnote 并另存原始视频和 PDF。

Orca 升级时先将配对配置提交到 Keystore 和 Tink AEAD 保护的 DataStore，再清理旧键。网络策略默认拒绝明文流量，仅放行 localhost、127.0.0.1、192.168.100.82、local 和 ts.net 及这两个后缀的子域。其他直连 IP 需在 app/src/main/res/xml/network_security_config.xml 中显式加入后重新构建。云端与同步服务使用 HTTPS。不要提交签名库、配对码、API 密钥或课堂笔记。

详见 [版本记录](CHANGELOG.md)。
