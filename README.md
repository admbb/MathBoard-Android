# MathBoard Android

面向三星平板（主力机型：**Samsung Galaxy Tab S10 FE+ / SM-X620**，13.1 寸 2880×1800 90Hz + 无源 EMR S Pen）的独立高性能安卓数学笔记应用项目。

## 项目状态
- 项目目录已初始化，等待导入 Gemini 任务模式生成的初步成品代码后进行整合、重构、功能补全与性能调优。

## 目标架构
- **Native Kotlin + Front-Buffered OpenGL ES 笔迹层**（`GLFrontBufferedRenderer` + `MotionEventPredictor` 240Hz 采样 + 悬停防误触 + EMR 侧键擦除）
- **零拷贝离线容器**（`WebViewAssetLoader`）+ **原生 OkHttp 桥接**（豆包 / Gemini 在线 OCR + Android Keystore 加密存储 + SAF PDF/笔记文件互通）
- **90Hz 满帧 + 2880×1800 脏矩形局部重绘 + 本机 DeX / 多窗口分屏适配**
