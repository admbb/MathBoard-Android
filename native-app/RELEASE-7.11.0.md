# MathBoard Studio Android 7.11.0 学段教学助手

SM-X620，versionCode 810。覆盖安装自 7.10.0，保留现有笔记和局域网配对。代码提交 6f0e517、4d233de。

## 使用

- 打开 AI 面板，首次默认初中。点击小学、初中或高中可切换整组卡片。再次打开或重启后会沿用所选学段。对话开始后，点击新对话可返回学段选择。
- 左上卡片固定解析当前画布。点击时重新取图，已有画布附件会被最新截图替换，其他附件保留。超出四张、无法截图或模型不支持图片时停止发送。其他卡片只发送完整指令和用户已添加的附件。
- Gemini 通过 systemInstruction、豆包与 DeepSeek 通过 system 消息传入学段规则。Orca 的用户消息将教学要求与问题分段，切换学段会重置本地会话引用。GeoGebra 公式沿用回复中的手动发送入口，演示建议由模型生成。
- IP 和端口在设置页查看。面板可见且应用在前台时，局域网空闲状态通过加密认证和 status.get 检查。成功后每 60 秒复查，失败后每 20 秒重试。绿点表示最近一次检查通过，不能保证每一次模型调用成功。

## 验收

- 执行 gradlew.bat --offline testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease，35 项 JVM 测试通过。新增 4 项覆盖学段恢复、12 张卡片、教学规则和带图片与追问历史的请求体。
- 独立 debug 包通过 MathSmokeRunner 的 ARM64 原生计算、套索、擦除、撤销重做回归。实测 330 dp 窄浮窗、全屏、切换和重启记忆。系统仍提示旧第三方原生库的 16 KB 兼容性问题，未在 16 KB 设备验证。测试结束已移除本次安装的两个 debug 包。
- 正式版在 SM-X620 冷启动，验证配对就绪、三个学段、服务列表隐藏地址。截图见 dist/MathBoard-v7.11.0-QA，release-primary、release-middle、release-high 和 provider 来自正式版。画布中的 60000 ms 超时文字为升级前已有的笔记内容。
- 未将用户笔记发送至模型，未逐卡评测生成结果、防超纲遵从率或 GeoGebra 作图效果。设备上的在线服务未配置密钥。
- MathBoard-v7.11.0-smx620-release-signed.apk 通过原证书、v1/v2/v3 签名和 4 KB 对齐检查。dist、Z:\chaos 与设备 base.apk 的 SHA-256 均为 224660D0DFBBAD4037EC161B1A0DCB3F5EE9283C1D30D2CE5178837D6252374C。
