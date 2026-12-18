# MathBoard Android 版本记录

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
