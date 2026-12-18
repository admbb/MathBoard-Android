# MathBoard Android 版本记录

## 7.18.0 · 840

- 新增[局域网协作](collab-server/README.md)、二维码邀请、浏览器批注、可选加密、翻页跟随与断线增量同步。远端变更会清除本地撤销历史，避免旧快照覆盖协作者内容。
- 笔记、PDF 和图库支持移动浮窗，对照顶栏统一间距。画笔盘改为半透明中心并朝左下角原位收拢。
- 视频卡支持抖音分享文本、短链与作品页链接。通过平台页面播放，受平台访问条件限制。

## 7.17.2 · 839

- 展开左下角画笔圆盘时贴合手势导航屏幕底边，收起按钮和设置面板保留安全间距。
- S Pen 钢笔和铅笔请求无缓冲输入，前缓冲只画新线段，正常帧提交后清理预览。软件回退保留预测。追加笔画使用单笔撤销及有上限的增量显示列表。
- SM-X620 独立测试包注入 240 个移动事件，7.17.1 与本版的处理函数中位数分别为 704 和 183 微秒，P95 分别为 1503 和 230 微秒。该测试不包含真实 EMR 采样和屏幕显示延迟。300 笔页面追加笔迹后硬件回放与直接绘制像素一致。
- 复验时用 -PinkTest 构建 assembleDebug 和 assembleDebugAndroidTest，安装后执行 adb shell am instrument -w -e ink true com.mathboard.nativeapp.debug.inktest.test/com.mathboard.nativeapp.MathSmokeRunner。仅在独立测试包中运行。

## 7.17.1 · 838

- ML Kit Digital Ink 升级至 19.0.0，适配 recognition 包名。ONNX Runtime Android 升级至 1.24.2。
- 保持原生库未压缩，自动检查 ZIP 16 KB 对齐和每个 ARM64 ELF 加载段。设备回归增加手写识别库加载和 ONNX 张量读写。

## 7.17.0 · 837

- 将 Android 构建升级到 AGP 9.5.3、Gradle 9.9.4、Kotlin 2.5.0、Compose BOM 2026.12.00 和 targetSdk 36。
- 配置进入 DataStore，凭证使用 Keystore 和 Tink。旧加密存储读取器用于升级兼容。
- 单个前缓冲层处理可写栏活动笔迹。工作台通过事件分发操作，StateFlow 发布当前会话。
- 旧版 JSON 首次保存前保留原始副本，新版以不可变页面和原子清单提交，图片、视频封面和 GGB 预览按哈希存放。降级需要旧版原始备份。
- 独立迁移包在 SM-X620 上读写历史 Debug 笔记副本，并用测试凭证验证迁移。60 页合成测试每页 200 条单点笔迹，共 30 张 512 像素 PNG 卡片。一次测试中索引约 8.3 ms，连续九次修改第一页文字卡并保存，中位数 16.3 ms，最大 20.4 ms。未计入手写采集与防抖时间。此结果不代表复杂讲义或 90 Hz 手写实测。

## 7.16.0 · 836

- 每栏独立缓存世界坐标显示列表，页面、主题、背景位图和内容变更触发重录。软件绘制直接回退。增加 300 笔硬件像素对比、变焦复用及位图换代测试。
- WorkspaceViewModel 保存当前笔记和分栏状态，管理写入队列、背景任务和 GGB 编辑目标。新建会话保留原偏好文件名和键名。原生动态几何使用 Compose Material 3。
- 加密迁移 Orca 配对信息，默认关闭全局明文网络。旧局域网地址不在允许列表时需更新主机配置。
- 九个 JNI 入口增加 Rust panic 边界。加入 macOS / Linux 编译脚本、ELF 校验及双任务 CI。
- 真机验收应使用独立调试本，分别验证明暗主题、手写、跨栏复制、GGB 回写、备份和导出。双栏各加载 PDF、GGB 与至少 300 笔，运行 adb shell dumpsys gfxinfo com.mathboard.nativeapp.debug reset 后连续书写 10 秒，再读取 adb shell dumpsys gfxinfo com.mathboard.nativeapp.debug framestats。与旧版在同设备、同内容及同刷新率下比较帧耗时和掉帧比例。CI 不代替该测试。

## 7.15.3 · 835

为笔记索引增加互斥保护，后台队列改用单消费者 Channel，切后台增加等待上限。GGB 预览按文件与缩略图内容区分缓存。

## 7.15.2 · 834

按笔记防抖写盘，首次写入前备份旧版。书架和对照选本使用元数据索引。拆出页面渲染、文档快照与 GGB 导入，清理旧弹窗代码。
