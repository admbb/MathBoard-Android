# MathBoard 四阶段迁移路线图

P0 立护栏，P1 拆底座，P2 拆上帝类，P3 特征模块化。每行单独提交，严格从上到下。纯搬迁若遇内部可见性或依赖环，先在前置 Refactor 卡解决，禁止在搬迁提交改逻辑。每卡可同步路线图与交接。Pure Move 允许 B 中最小模块接线及原样迁移对应测试。

路径相对 native-app，根目录的 AGENTS.md、scripts、docs 和 .github 除外。B 表示 settings.gradle.kts、根和模块 build.gradle.kts。S 表示 app/src/main/java/com/mathboard/nativeapp，U 为 S/ui/gemini，T 为对应单元和设备测试。目录包含子路径。

## G · 每卡阻断验证

从仓库根目录执行，使用有原生 Ink 运行库的 Linux x86_64、JDK 17 与 Android SDK 37.2。Windows 不支持该 Ink JVM 原生库，普通单测不能替代。
```bash
bash scripts/check-architecture.sh
cd native-app
./gradlew --no-daemon -PnativeInkJvm testDebugUnitTest nativeInkCheck assembleDebug
pwsh -File ./verify-apk.ps1 app/build/outputs/apk/debug/app-debug.apk
```
Windows 本地替代环境（2026-12-20 验证）：在已配好便携虚拟机的开发机执行 `pwsh -File E:/AI/tool/mathboard-ink-vm/run-ink.ps1`。脚本通过 Gradle 读取 nativeInkCheck 的类路径并核对过滤器与原生开关，在无网络的 Linux x86_64 虚拟机用 JUnitCore 执行原始类。要求 Gradle、16 KB 校验、JUnit 全部成功且串口输出 INK_EXIT=0。测试类、过滤器或模块路径变化时先更新本地适配器。此脚本只在本机，Linux CI 保留原 Gradle 任务。

按用户最新要求，逐卡验收无需连接真机。保留独立包构建及自动化门禁，真机结果未经实测不得标记通过。CI 在 Linux 核对 relay、Rust、Android。P0-03 起所有模块必须执行 detekt。

## R · Release
在 native-app 执行 `./gradlew --no-daemon assembleRelease` 和 `pwsh -File ./verify-apk.ps1 app/build/outputs/apk/release/app-release-unsigned.apk`。核查 R8、原生符号、历史备份往返和各模块依赖，禁止直接安装未签名产物。

| ID | 状态 | 类型 | 目标 | 非目标 | 允许路径 | 验收 |
|---|---|---|---|---|---|---|
| P0-01 | DONE | Refactor | 架构控制面、依赖检查与 CI | 业务逻辑 | AGENTS.md、docs/architecture/**、scripts/check-architecture.sh、.github/workflows/ci.yml | G |
| P0-02 | DONE | Refactor | 集中版本目录并迁移插件和依赖坐标 | 升级版本 | gradle/libs.versions.toml、B | G |
| P0-03 | DONE | Refactor | 启用全模块 detekt，固化基线并对比基准分支，禁止新增豁免 | 批量格式化 | B、detekt-baseline.xml、config/detekt/**、scripts/check-architecture.sh、.github/workflows/ci.yml | G |
| P0-04 | DONE | Refactor | 补齐工具坞、轮盘、学段、存储、Ink、协作回归与独立测试包基线 | 改变生产行为 | app/src/test/**、app/src/androidTest/** | G |
| P1-01 | DONE | Refactor | 建立跨模块公开合同、解除模型对上层引用，分离 Ink 编解码端口与 PDF 绘制端口 | 移动目录 | S/model、S/storage、S/canvas、S/math、S/network、S/MainActivity.kt、T | G |
| P1-02 | DONE | Pure Move | 抽离 :core:model，保持序列化名称 | 修改字段 | S/model、core/model | G |
| P1-03 | DONE | Pure Move | 抽离 :core:storage 和存储测试 | 更改文件格式 | S/storage、core/storage | G |
| P1-04 | DONE | Refactor | 复核并补齐正常加载 committed、last = doc.snapshot() 及恢复副本隔离 | 迁移协议 | core/storage | G |
| P1-05 | DONE | Pure Move | 抽离 :core:math、NativeMathRenderer、Rust JNI 与计算引擎 | 改动 Rust 符号 | S/math、S/rust、S/canvas/NativeMathRenderer.kt、app/src/main/jniLibs/arm64-v8a/libmathboard_core.so、rust-core/build-android.{sh,ps1} 仅接线、core/math | G |
| P1-06 | DONE | Pure Move | 抽离 :core:network 的共享网络与镜像策略 | 迁移上层状态 | S/network、core/network | G |
| P1-07 | DONE | Refactor | 校验 HTTPS 来源、逐跳限制、SHA-256 与续传回退 | 更换模型 | core/network、S/network | G |
| P1-08 | DONE | Pure Move | 抽离 :core:ui-kit 主题与无业务依赖的控件 | 视觉调整 | U/GeminiTheme.kt、U/GeminiDesignTokens.kt、core/ui-kit | G |
| P1-09 | DONE | Refactor | 实现 FloatingWindowScaffold、WorkspaceSheetContainer 并验证滚动唯一性 | 改变动效和功能 | core/ui-kit、U、T | G |
| P2-01 | DONE | Refactor | 向下抽接口，切出 InputRouter、StrokePipeline、SelectionController | 换笔刷 | S/canvas、S/MainActivity.kt、S/collab/{RemoteInk,CollabSessionController}.kt、S/feature/presentation/ProjectionViewport.kt、T | G |
| P2-02 | DONE | Pure Move | 移动画布、PageRenderCache 和墨迹实现至 :engine:ink | 缓存策略变更 | S/canvas、S/ink/{PalmRejectionController,SmartShapeRecognizer}.kt、S/feature/presentation/ProjectionViewport.kt、gradle/libs.versions.toml、engine/ink | G |
| P2-03 | DONE | Refactor | 落实三页 RenderNode、文档级 InkMeshStore、常数签名和后台预建 | 修改笔迹格式 | engine/ink、S/CompareWorkspace.kt、S/MainActivity.kt、T | G |
| P2-04 | DONE | Refactor | 拆解 GeminiWorkspaceChrome 和 MainActivity，Activity 约 150 行，事件交由协调器 | 重绘 UI | S/*.kt、U、T | G |
| P3-01 | DONE | Pure Move | 抽离 :feature:notebook 的书架、分页、对照 | 改存储 | S/Notebook*.kt、S/CompareWorkspace.kt、U、feature/notebook | G |
| P3-02 | DONE | Pure Move | 抽离 :feature:calculator 面板及宿主 | 改算术 | U/Calc*.kt、U/RustCalcSheet.kt、U/GraphViewport.kt、U/WindowLayoutStore.kt → core/storage、U/AgslGeminiShaders.kt → core/ui-kit、feature/calculator | G |
| P3-03 | DONE | Pure Move | 抽离 :feature:collab 服务与房间面板 | 改协议 | S/collab、U/CollabRoomSheet.kt、U/WorkspaceLanSyncSheet.kt、feature/collab | G |
| P3-04 | DONE | Refactor | 回归本机房主 6 小时 PARTIAL_WAKE_LOCK、通知时序和省电提示 | 新增权限 | feature/collab、T | G |
| P3-05 | DONE | Pure Move | 抽离 :feature:ocr、识别路由与结果面板 | 改模型目录 | S/ink、S/network、S/RecognitionActions.kt、U/WorkspaceOcrResultSheet.kt、feature/ocr | G |
| P3-06 | DONE | Pure Move | 抽离 :feature:ai 和 :feature:media-window 中已解耦的面板 | 改变浮窗行为 | U/GeminiAssistantSheet.kt、U/GeoGebraWindowHost.kt、U/VideoPlayerWindowHost.kt、S/geo、S/network/{TutorClient,VideoCoverResolver,DouyinShare}、U/{MediaWindowState,TeachingWelcome,MarkdownBlockRenderer,GeminiVoiceWaveform}.kt、feature/ai、feature/media-window | G |
| P3-07 | DONE | Refactor | GeoGebra 与视频共用浮窗壳，清理失效装配，Release 对齐与最终依赖验收 | 改资源、符号或发布 | feature/media-window、core/ui-kit、S、B、scripts/check-architecture.sh、.github/workflows/ci.yml | G + R |

P1-01 补充 · DONE · Refactor · S/storage/VersionHistoryStore.kt 仅公开历史记录合同，保持 P1-03 纯搬迁。验证 G。

P1-08 前置 · DONE · Refactor · U/GeminiDesignTokens.kt 仅公开跨模块控件，不调整 UI。验证 G。

P3-01 前置 · DONE · Refactor · U 中书架与对照的状态、操作、预览和公共胶囊。仅拆接口与跨模块装配，验证 G。

P3-02 前置 · DONE · Refactor · U 计算器状态与绘图回调、窗口模式归入 WindowLayoutStore，后续原样移到 core/storage。仅拆接口与跨模块装配，验证 G。

P3-03 前置 · DONE · Refactor · S/collab、S/WorkspaceBootstrap.kt、U 中协作装配、公开跨模块回归测试入口。仅拆接口与跨模块装配，验证 G。

P3-05 前置 · DONE · Refactor · U 结果页、设置、导航与 S/network/OfflineOcrRouter.kt，清除已拆函数的旧豁免。仅拆接口与跨模块装配，验证 G。

P3-05 前置 · DONE · Refactor · T/MathEngineAndPalmTest.kt 和 T/network/OfflineOcrTest.kt 原样归拢解码用例。仅拆接口与跨模块装配，验证 G。

P3-06 前置 · DONE · Refactor · U 中助手与媒体宿主、工作区装配，S/network 抽取 TutorClient 接口，保留旧宿主的局部类型别名。仅拆接口与跨模块装配，验证 G。

I-01 · DONE · Refactor · feature/media-window 抖音播放器及回归测试。保持 24 张原任务卡与独立分支不变，验证 G。

I-02 · DONE · Refactor · core/model、storage、math、engine/ink 与 AI 插入链路，富文本卡片、自由套索及相关测试。保持 24 张原任务卡与独立分支不变，验证 G。

I-03 · DONE · Refactor · app/network 与设置页在线多模型、离线镜像配置及测试。保持 24 张原任务卡与独立分支不变，验证 G。

I-04 · DONE · Refactor · app、core/ui-kit 和 feature 统一胶囊、弧形笔宽、底栏避让、侧栏与浮窗外观，不改几何公式。保持 24 张原任务卡与独立分支不变，验证 G。

I-05 · DONE · Refactor · core/math 教学计算、方程、矩阵、数表与 app JVM 回归，不接入 UI。保持 24 张原任务卡与独立分支不变，验证 G。

I-06 · DONE · Refactor · feature/calculator 与 app 装配、engine/ink 教学公式插入、OCR 送算与绘图联动。保持 24 张原任务卡与独立分支不变，验证 G。

I-07 · DONE · Refactor · app 7.22.1 版本对齐及设备测试源码、engine/ink debug 测试接口、core/storage 快照回归。验证 G、assembleDebugAndroidTest 和 Release 16 KB，不安装到真机。

I-08 · DONE · Refactor · feature/collab 远端非当前页缓存失效、app/MainActivity 双栏恢复预取、StaticPageCheck 热页回归。验证 G、设备测试编译和 Release 16 KB，不改变协议。

I-09 · DONE · Refactor · app/storage 官方目录与预览图加载、app/ui/gemini 元件市场网格和大图、app 单测、版本 856。验证 G、Release 16 KB 与官方图源。不改本地元件格式。

I-10 · DONE · Refactor · core/math 规范化与原生公式布局、feature/ocr 和 app/network 清洗、app 单测及版本 857。验证 G、数学专项及 Release 16 KB，不改变文档格式。

I-11 · DONE · Refactor · feature/collab 协议和跟随、engine/ink 变换钩子、app 工作区和版本 858、两端 viewer、collab-server 及测试。验证 G、协作专项、npm test 和 Release 16 KB，不修改文档存储。

## 7.23 模块收口

各卡执行 G。Windows 通过 Linux 虚拟机执行原生 Ink。保持存储格式、协议及界面不变。

I-12 · DONE · Pure Move · feature/ocr 与 llama-ocr · 归位 Paddle VL 原生库并同步编译输出。 验证 G。

I-13 · DONE · Refactor · app/storage、app/network、core/storage · 注入 WebDAV 凭据与共享客户端，保留原配置键。 验证 G。

I-14 · DONE · Pure Move · core/storage · 迁入 WebDAV 归档及其专用 HTTP 客户端，保留包名。 验证 G。

I-15 · DONE · Refactor · engine/ink · 抽离画布视口、动画和翻页手势。 验证 G。

I-16 · DONE · Refactor · engine/ink · 分离卡片命令、四角变换、套索手势及画布捕获。 验证 G。

I-17 · DONE · Refactor · engine/ink · 分离画布绘制与激光笔轨迹，不更改笔刷算法。 验证 G。

I-18 · DONE · Refactor · app/network、core/model、feature/ai、core/network、测试及 Detekt · 拆分 Orca 配对、通道和指令，配置由应用注入。 验证 G。

I-19 · DONE · Pure Move · core/network · 迁入 Orca、附件、握手及 7 项协议测试。 验证 G。

I-20 · DONE · Refactor · engine/ink、app/androidTest · 设备测试改用画布只读接口，保留原判定。 验证 G。

I-21 · DONE · Refactor · scripts、verify-apk.ps1、docs/architecture · 固定控制器、库归属和 1200 行上限，检查 APK 三个必需原生库。 验证 G。

I-22 · DONE · Refactor · core/model、core/storage、core/network、app/network 和启动装配、PromptCustomizationTest。支持分学段覆写、全局补充、OCR 默认回退及模板存储。验证 G 与 app 四组专项测试，不更改文档或协议。

I-23 · DONE · Refactor · feature/ai 助教输入区及 app/ui/gemini 设置面板。共享提示词表单与快捷发送，独立窗口和设置侧栏各自持有单一滚动容器。验证 G 与 app 四组专项测试。
