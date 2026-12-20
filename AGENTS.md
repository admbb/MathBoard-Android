# MathBoard Android 工程约定

## 现场基线
2026-12-20，main c807749 为 7.22.0 / 854。启动时工作区为 7.22.1-smx620 / 855，存在未提交改动。先复核 git 状态，禁止覆盖、清理或顺手提交其他工作。构建根目录为 native-app，JDK 17，AGP 9.5.3，Kotlin 2.5.0，SDK 29 / 36 / 37.2。目标平板 SM-X620，arm64-v8a，90 Hz。

## 模块依赖白名单
表中每一行只允许直接依赖右列项目，测试配置同样受限。构建顺序为 core → engine → feature → app。

|调用方|允许的被依赖方|
|---|---|
|:core:model|无项目依赖|
|:core:math、:core:ui-kit|:core:model|
|:core:storage、:core:network|:core:model、:core:math|
|:engine:ink|:core:model、:core:math、:core:ui-kit|
|:feature:各业务|任意 core 和 :engine:ink|
|:app|任意 core、:engine:ink、feature|

同级功能通过事件和由 app 装配的接口协作。存储需要 Ink 编解码时使用注入端口。禁止反向引用、模块间共享源码目录、绕过 Gradle 的本地产物依赖。UI 可搬迁，交互、布局与主题保持一致。

## Micro-PR
按路线图顺序单卡 DOING。Pure Move 只移动源码与资源并接通构建，保留包名、内容和行为。可见性、接口或行为调整放独立 Refactor 卡。每卡先跑路线图 G，全绿后置 DONE、追加交接、显式暂存本卡路径、检查 git diff --cached、单卡提交。失败保留 DOING 并报告真实退出码，不跳过测试、不合并卡、不自动推送。切换 Agent 时从最近绿灯提交继续。

禁止新增敏感省电权限。保持 .mathnote、PagedStore v2、协作版本对、GeoGebra 离线资源及 JNI 包名和符号。禁止回收共享铅笔纹理。Debug 和 Release 均保留未压缩且 ZIP / ELF 16 KB 对齐的 libmathboard_core.so 与 libink.so。迁移及真机测试只用独立包和测试副本。

## 接力启动指令
1. 读 AGENTS.md、路线图、ADR 和交接末尾五行。
2. 执行 git status -sb 与 git log -3 --oneline，核实 SDK 和待保留改动。
3. 只恢复唯一 DOING 卡，否则按顺序领取第一张 TODO 卡。
4. 严守路径与 G 门禁，全绿再记录和提交，继续下一卡。
