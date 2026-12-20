# 架构接力日志

每张绿灯卡只追加以下五行。Commit 使用唯一提交主题或卡号，避免自引用哈希。通过 git log --oneline --grep 查询实际提交。失败卡保留在路线图 DOING。

```
Date & Commit | YYYY-MM-DD · subject
Card ID | ID
Verified Commands | 命令与退出码
Risks & Notes | 遗留风险、真机证据与未测项
Next Card ID | ID 或 END
```

Date & Commit | 2026-12-20 · chore(p0-01): establish architecture rules and CI gates
Card ID | P0-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (119 JVM + 2 Linux Ink, 16 KB) / assembleDebugAndroidTest 0
Risks & Notes | 基线前置修复 f6009df。用户免真机，不推送。隔离基线不含 855 未提交业务。
Next Card ID | P0-02

Date & Commit | 2026-12-20 · refactor(p0-02): centralize plugin and dependency versions
Card ID | P0-02
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (119+2) / 855 testDebugUnitTest assembleDebug assembleDebugAndroidTest 0 / verify-apk.ps1 0
Risks & Notes | 保持已提交 854 和工作区 855 版本号差异。
Next Card ID | P0-03

Date & Commit | 2026-12-20 · chore(p0-03): enforce detekt across modules with a non-growing baseline
Card ID | P0-03
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (119+2, 16 KB) / working tree detekt 0
Risks & Notes | 初始基线 228 条，含 854 的 186 条及工作区 855 的 42 条额外存量。
Next Card ID | P0-04

Date & Commit | 2026-12-20 · test(p0-04): cover workspace identities and erased ink disk-to-peer recovery
Card ID | P0-04
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (122+2, 16 KB)
Risks & Notes | -PinkTest assembleDebug assembleDebugAndroidTest 0，aapt 确认独立 .debug.inktest 包。
Next Card ID | P1-01

Date & Commit | 2026-12-20 · refactor(p1-01): isolate page codec, PDF painter and backup notifications
Card ID | P1-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (122+2, 16 KB)
Risks & Notes | 装配与 WebDAV、素材下载留在 app。模型、存储和数学的跨模块入口已开放。
Next Card ID | P1-02

Date & Commit | 2026-12-20 · refactor(p1-02): move unchanged notebook models to :core:model
Card ID | P1-02
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (122+2, 16 KB)
Risks & Notes | 四个文件 R100，保留 Kotlin 包名与序列化插件。
Next Card ID | P1-03

Date & Commit | 2026-12-20 · refactor(p1-01): expose version history to backup adapters
Card ID | P1-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (122+2, 16 KB)
Risks & Notes | 补充合同，保持前序卡状态和原搬迁顺序。
Next Card ID | P1-03

Date & Commit | 2026-12-20 · refactor(p1-03): move persistence and storage tests into :core:storage
Card ID | P1-03
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (122+2, 16 KB)
Risks & Notes | 11 份实现和 3 份单测 R100，跨模块集成测试留在 app。
Next Card ID | P1-04

Date & Commit | 2026-12-20 · fix(p1-04): seed detached page snapshots after verified loads
Card ID | P1-04
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (124+2, 16 KB)
Risks & Notes | 50 页改点只编码 1 页，历史与失败读取后改标题编码 0 页。
Next Card ID | P1-05

Date & Commit | 2026-12-20 · refactor(p1-05): move math renderer, calculators and Rust JNI to :core:math
Card ID | P1-05
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (124+2, 16 KB)
Risks & Notes | JNI 文件与二进制 R100，两个 Rust 构建入口仅更新复制路径。
Next Card ID | P1-06

Date & Commit | 2026-12-20 · refactor(p1-06): move shared HTTP pool into :core:network
Card ID | P1-06
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (124+2, 16 KB)
Risks & Notes | 共享客户端 R100，镜像策略与分词同文件，分离逻辑归 P1-07。
Next Card ID | P1-07

Date & Commit | 2026-12-20 · refactor(p1-07): validate OCR mirrors, byte ranges and hashes in core network
Card ID | P1-07
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (131+2, 16 KB)
Risks & Notes | 复用 855 镜像策略与测试。设置页编辑器仍在原工作区，独立分支读取已保存的镜像配置。
Next Card ID | P1-08

Date & Commit | 2026-12-20 · refactor(p1-08): expose shared Compose tokens before relocation
Card ID | P1-08
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (131+2, 16 KB)
Risks & Notes | 仅移除 internal，不变更 UI。
Next Card ID | P1-08

Date & Commit | 2026-12-20 · refactor(p1-08): move theme and shared Compose controls to :core:ui-kit
Card ID | P1-08
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (131+2, 16 KB)
Risks & Notes | 主题与组件 R100，颜色和尺寸不变。
Next Card ID | P1-09

Date & Commit | 2026-12-20 · refactor(p1-09): share window surfaces and assign one scroll owner per sheet
Card ID | P1-09
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (132+2, 16 KB)
Risks & Notes | 四个静态表单由外层滚动，其他面板保持内容滚动。计算器与资料窗复用壳。
Next Card ID | P2-01

Date & Commit | 2026-12-20 · refactor(p2-01): split input routing, stroke sampling and selection translation
Card ID | P2-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (132+2, 16 KB)
Risks & Notes | 抽出远程墨迹绘制接口。下卡连同无上层依赖的投屏变换与手掌过滤一起原样迁移。
Next Card ID | P2-02

Date & Commit | 2026-12-20 · refactor(p2-02): relocate 29 unchanged canvas and input files to :engine:ink
Card ID | P2-02
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (132+2, 16 KB)
Risks & Notes | 29 文件 R100。显式声明原 classpath 的 androidx.collection 1.6.0。
Next Card ID | P2-03

Date & Commit | 2026-12-20 · refactor(p2-03): scope meshes by document and warm three-page render windows
Card ID | P2-03
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 复用 855 缓存算法，加入文档隔离和窗口释放测试。未测硬件帧率。
Next Card ID | P2-04

Date & Commit | 2026-12-20 · refactor(p2-04): delegate workspace events, launchers and bootstrap outside Activity
Card ID | P2-04
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | Activity 792→176 行，保留公开零参构造。工作区接口和滚动策略独立。
Next Card ID | P3-01

Date & Commit | 2026-12-20 · refactor(p3-01): separate notebook panel and comparison contracts
Card ID | P3-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 抽出笔记操作、预览、对照控制与共享胶囊。
Next Card ID | P3-01

Date & Commit | 2026-12-20 · refactor(p3-01): move notebook shelf, page navigation and comparison to :feature:notebook
Card ID | P3-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 五个文件 R100，应用层保留 Android 绑定和预览实现。
Next Card ID | P3-02

Date & Commit | 2026-12-20 · refactor(p3-02): decouple calculator state and split graph controls
Card ID | P3-02
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 分离绘图编辑与窗口控制，移除 4 项 Detekt 豁免。
Next Card ID | P3-02

Date & Commit | 2026-12-20 · refactor(p3-02): move calculator and graph panels into :feature:calculator
Card ID | P3-02
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 6 个文件原样迁移，窗口配置归 storage，极光描边归 ui-kit。
Next Card ID | P3-03

Date & Commit | 2026-12-20 · refactor(p3-03): isolate collaboration workspace and sync callbacks
Card ID | P3-03 前置
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 协作宿主改用应用上下文与工作区接口，保留原房间协议。
Next Card ID | P3-03

Date & Commit | 2026-12-20 · refactor(p3-03): move relay, client and room sheets to :feature:collab
Card ID | P3-03
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (136+2, 16 KB)
Risks & Notes | 14 个文件 R100。中继测试沿用 app 下真实网页资源。
Next Card ID | P3-04

Date & Commit | 2026-12-20 · refactor(p3-04): bound host CPU lease and guard notification refresh
Card ID | P3-04
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139+2, 16 KB)
Risks & Notes | 仅本机房主监听成功后获取 6 小时限时锁，停止释放。新增 3 项生命周期测试，未真机测耗电。
Next Card ID | P3-05

Date & Commit | 2026-12-20 · refactor(p3-05): route OCR destinations through app callbacks
Card ID | P3-05 前置
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139+2, 16 KB)
Risks & Notes | 保留识别结果操作和视图，移除两项复杂度豁免。
Next Card ID | P3-05

Date & Commit | 2026-12-20 · test(p3-05): colocate Pix2Text decoder regression with OCR tests
Card ID | P3-05 前置
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139+2, 16 KB)
Risks & Notes | 解码测试原样移动。仅统计当前 Gradle 模块，忽略上次尝试的 OCR 模块旧报告。
Next Card ID | P3-05

Date & Commit | 2026-12-20 · refactor(p3-05): move offline OCR engines, router and results to :feature:ocr
Card ID | P3-05
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139+2, 16 KB)
Risks & Notes | 8 个文件 R100。保留 Activity 识别入口与在线凭证装配，未改模型目录。
Next Card ID | P3-06

Date & Commit | 2026-12-20 · refactor(p3-06): introduce tutor and media window contracts
Card ID | P3-06 前置
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139+2, 16 KB)
Risks & Notes | 引入 TutorClient 和 MediaWindowState。应用负责客户端与 UI 绑定，保留旧宿主类型别名。
Next Card ID | P3-06

Date & Commit | 2026-12-20 · refactor(p3-06): move assistant and media panels to separate features
Card ID | P3-06
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139+2, 16 KB)
Risks & Notes | 12 个文件 R100。应用仍持有网络凭证与具体客户端，媒体模块持有播放器及 GeoGebra 控制器。
Next Card ID | P3-07

Date & Commit | 2026-12-20 · refactor(p3-07): share media frames and enforce complete module and release checks
Card ID | P3-07
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (139 JVM + 2 Linux Ink) / gradlew.bat --no-daemon assembleRelease assembleDebugAndroidTest 0 / verify-apk.ps1 Debug + Release 0 (9 ELF, ZIP, 9 Rust JNI exports each) / cargo test --locked 12 passed / npm test 1 passed + 44 assets in LF Git archive
Risks & Notes | Windows checkout CRLF differs from npm LICENSE bytes. Android test APK compiled after restoring shared RustCalcSheet adapter. Unsigned Release. No device, GitHub run or merge into original dirty worktree.
Next Card ID | NONE

Date & Commit | 2026-12-20 · feat(i-01): restore official Douyin embeds and sandbox playback
Card ID | I-01
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (140+2, 16 KB)
Risks & Notes | 保留共享窗口，回归旧链接与短链回退，未实测网络播放。
Next Card ID | I-02

Date & Commit | 2026-12-20 · feat(i-02): insert full rich AI replies and resize cards and free selections
Card ID | I-02
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (144+2, 16 KB)
Risks & Notes | 保留现有模块边界和三页缓存，回归历史文本、公式混排、四角缩放与自由套索。
Next Card ID | I-03

Date & Commit | 2026-12-20 · feat(i-03): select saved model IDs and configure the offline OCR mirror
Card ID | I-03
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (145+2, 16 KB)
Risks & Notes | 兼容原模型 ID，保留 Q4 和 Q8 切换。未联网调用外部模型。
Next Card ID | I-04

Date & Commit | 2026-12-20 · refactor(i-04): unify controls and floating panels across workspace modules
Card ID | I-04
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (145+2, 16 KB)
Risks & Notes | 保留共享浮窗壳与模块接口，WheelLayout 未改，未实测主题和触控。
Next Card ID | I-05

Date & Commit | 2026-12-20 · feat(i-05): add teaching arithmetic, equation and matrix engines
Card ID | I-05
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (153+2, 16 KB)
Risks & Notes | 新增 8 项教学计算回归，未修改现有 Rust 接口。
Next Card ID | I-06

Date & Commit | 2026-12-20 · feat(i-06): connect teaching calculator to ink, graphing and formula cards
Card ID | I-06
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (153+2, 16 KB)
Risks & Notes | 保留模块间接口和共享浮窗，未做设备验收。
Next Card ID | I-07

Date & Commit | 2026-12-20 · test(i-07): verify 7.22.1 page snapshots and build instrumentation probes
Card ID | I-07
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (156+2, 16 KB)
Risks & Notes | assembleDebugAndroidTest、assembleRelease 与 Release verify-apk.ps1 均通过，设备用例仅编译。
Next Card ID | I-08

Date & Commit | 2026-12-20 · fix(i-08): refresh inactive collaboration pages and warm both panes on resume
Card ID | I-08
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (156+2, 16 KB)
Risks & Notes | assembleDebugAndroidTest、assembleRelease、Release 16 KB 与 Debug 签名通过。未做物理设备测试，未推送。
Next Card ID | 无待执行集成卡

Date & Commit | 2026-12-20 · feat(i-09): browse official Excalidraw library previews before installation
Card ID | I-09
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (158+2, 16 KB)
Risks & Notes | 官方目录 232 条，实取 4 张 JPG/PNG，设备测试包和 Release 构建通过，Release 16 KB 通过。未执行真机测试。
Next Card ID | 无待执行集成卡

Date & Commit | 2026-12-20 · fix(i-10): normalize OCR delimiters and lay out nested TeX in native cards
Card ID | I-010
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (162+2, 16 KB)
Risks & Notes | 数学专项 21 项、Debug 和 Release 构建、Release 16 KB 通过。临时模拟 Canvas 验证绘制指令，未做设备验收。
Next Card ID | 无待执行集成卡

Date & Commit | 2026-12-20 · feat(i-11): follow the host viewport across Android and web classrooms
Card ID | I-011
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 (164+2, 16 KB)
Risks & Notes | 协作专项、npm test、Chrome 本地中继滚轮暂停与恢复、设备测试包编译、Release 16 KB 通过。未真机联测。
Next Card ID | 无待执行集成卡

Date & Commit | 2026-12-20 · ba6afda
Card ID | I-12
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | feature/ocr 与 llama-ocr · 归位 Paddle VL 原生库并同步编译输出。未做真机验收。
Next Card ID | I-13

Date & Commit | 2026-12-20 · 436bb53
Card ID | I-13
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | app/storage、app/network、core/storage · 注入 WebDAV 凭据与共享客户端，保留原配置键。未做真机验收。
Next Card ID | I-14

Date & Commit | 2026-12-20 · 2b17ffa
Card ID | I-14
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | core/storage · 迁入 WebDAV 归档及其专用 HTTP 客户端，保留包名。未做真机验收。
Next Card ID | I-15

Date & Commit | 2026-12-20 · f3129b7
Card ID | I-15
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | engine/ink · 抽离画布视口、动画和翻页手势。未做真机验收。
Next Card ID | I-16

Date & Commit | 2026-12-20 · 1b9c960
Card ID | I-16
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | engine/ink · 分离卡片命令、四角变换、套索手势及画布捕获。未做真机验收。
Next Card ID | I-17

Date & Commit | 2026-12-20 · eb356fb
Card ID | I-17
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | engine/ink · 分离画布绘制与激光笔轨迹，不更改笔刷算法。未做真机验收。
Next Card ID | I-18

Date & Commit | 2026-12-20 · f8c5b08
Card ID | I-18
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | app/network、core/model、feature/ai、core/network、测试及 Detekt · 拆分 Orca 配对、通道和指令，配置由应用注入。未做真机验收。
Next Card ID | I-19

Date & Commit | 2026-12-20 · 4247c8f
Card ID | I-19
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0
Risks & Notes | core/network · 迁入 Orca、附件、握手及 7 项协议测试。未做真机验收。
Next Card ID | I-20

Date & Commit | 2026-12-20 · 2ebeeaa
Card ID | I-20
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 / assembleRelease / assembleDebugAndroidTest / signed APK 16 KB
Risks & Notes | engine/ink、app/androidTest · 设备测试改用画布只读接口，保留原判定。未做真机验收。
Next Card ID | I-21

Date & Commit | 2026-12-20 · ci: guard module ownership, canvas size and packaged JNI libraries
Card ID | I-21
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 / assembleRelease / assembleDebugAndroidTest / signed APK 16 KB
Risks & Notes | scripts、verify-apk.ps1、docs/architecture · 固定控制器、库归属和 1200 行上限，检查 APK 三个必需原生库。未做真机验收。
Next Card ID | SM-X620 独立签名测试包回归（ADB 离线，待验证）

Date & Commit | 2026-12-20 · 1b18534
Card ID | I-22
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 / :app:testDebugUnitTest 四组专项 0
Risks & Notes | 过滤器仅适用于 app 测试，根任务未限定模块时 engine:ink 无匹配用例。未连接真实模型。
Next Card ID | I-23

Date & Commit | 2026-12-20 · feat(ai): manage custom prompts and send templates from the assistant
Card ID | I-23
Verified Commands | bash scripts/check-architecture.sh 0 / run-ink.ps1 0 / :app:testDebugUnitTest 四组 13 项通过 / assembleDebug 0
Risks & Notes | ADB 未列出平板，未实测软键盘、截图发送与真实服务。
Next Card ID | SM-X620 独立包回归
