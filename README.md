<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/floryx-title-dark-v2.svg" />
    <img src="docs/assets/floryx-title-v2.svg" alt="Floryx" width="100%" />
  </picture>

  <p>Android 端侧多模态 AI 执行客户端，集成多协议模型推理、屏幕视觉与无障碍操控、用户态 Alpine Linux 及 SAF 文件工作区。</p>

  <p>
    <a href="https://github.com/vvjee799-tech/Floryx/releases/tag/v1.4.1"><img src="https://img.shields.io/badge/release-v1.4.1-18181b?style=flat-square&labelColor=09090b" alt="Release v1.4.1" /></a>
    <img src="https://img.shields.io/badge/android-8.0%2B%20(API%2026%2B)-18181b?style=flat-square&labelColor=09090b" alt="Android 8.0+ (API 26+)" />
    <img src="https://img.shields.io/badge/stack-Kotlin%202.0%20%7C%20Compose-18181b?style=flat-square&labelColor=09090b" alt="Kotlin 2.0 | Compose" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-18181b?style=flat-square&labelColor=09090b" alt="MIT License" /></a>
  </p>

  <p>
    <a href="#overview">架构概览</a> &middot;
    <a href="#modules">核心模块</a> &middot;
    <a href="#installation">安装与配置</a> &middot;
    <a href="#security">安全边界</a> &middot;
    <a href="#build">本地构建</a> &middot;
    <a href="#docs">文档索引</a>
  </p>
</div>

---

<a id="overview"></a>

## 架构概览

Floryx (`com.floryx.app`) 将模型协议接入、屏幕感知与设备交互、用户态 Linux 运行时、SAF 手机文件夹工作区与定时调度整合到统一的任务状态机与持久化检查点链路（`FlowChatDatabase` v20）中。聊天页面、悬浮窗、系统数字助手与跨应用分享共用同一执行内核。

| 模块 | 核心职责 | 关键实现与量化边界 |
| --- | --- | --- |
| 模型与上下文治理 | 多服务商推理、联网搜索、附件解析与检查点压缩 | 10 家预设 + OpenAI 兼容接口；DeepSeek 1M 策略 / 默认 24k-32k Token 预算；Room v20 |
| 屏幕感知与设备交互 | 控件树读取、视觉点击定位、自适应滚动与系统指令通道 | 无障碍服务 + Android 11+ 截屏（4 MiB 上限）；两阶段视觉定位；Shizuku 13.1.5 / libsu 6.0.0 |
| Linux 运行时与工作区 | 免 Root 用户态命令行与 SAF 手机目录有界读写 | PRoot 5.1.107.98 + Alpine 3.24.2（16 KB ELF 对齐）；4 并发 / 600 s 上限；SHA-256 写回校验 |
| 多入口与任务调度 | 主界面、悬浮窗、系统助手、分享与周期定时任务 | Jetpack Compose + Material 3；Android 12+ 精确闹钟；最近 200 条运行记录与重启恢复 |

<details>
<summary>界面交互演示 (功能 01 - 08)</summary>

以下动图基于 Floryx v1.3.0 原生界面录制与截图剪辑，对话内容为演示数据。

<table>
  <tr>
    <td width="50%" valign="top">
      <strong>01 · 模型与服务商</strong><br />
      选择预设服务商或接入自定义 OpenAI 兼容接口。<br /><br />
      <img src="docs/assets/floryx-features/floryx-01-providers.gif" alt="01 模型与服务商" width="100%" />
    </td>
    <td width="50%" valign="top">
      <strong>02 · 日常对话</strong><br />
      从侧栏新建会话并进行多轮文本对话。<br /><br />
      <img src="docs/assets/floryx-features/floryx-02-chat.gif" alt="02 日常对话" width="100%" />
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>03 · 分步问答</strong><br />
      通过结构化澄清问答面板选择选项并生成结果。<br /><br />
      <img src="docs/assets/floryx-features/floryx-03-clarification.gif" alt="03 分步问答" width="100%" />
    </td>
    <td width="50%" valign="top">
      <strong>04 · 会话预设</strong><br />
      保存常用会话参数并在新会话中直接复用。<br /><br />
      <img src="docs/assets/floryx-features/floryx-04-presets.gif" alt="04 会话预设" width="100%" />
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>05 · 命令行环境</strong><br />
      查看内置 Alpine Linux 终端与 AI 命令开关。<br /><br />
      <img src="docs/assets/floryx-features/floryx-05-command.gif" alt="05 命令行环境" width="100%" />
    </td>
    <td width="50%" valign="top">
      <strong>06 · 文件工作区</strong><br />
      通过 SAF 授权并绑定手机本地文件夹。<br /><br />
      <img src="docs/assets/floryx-features/floryx-06-workspace.gif" alt="06 文件工作区" width="100%" />
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>07 · 悬浮助手</strong><br />
      开启悬浮入口并展开跨应用助手面板。<br /><br />
      <img src="docs/assets/floryx-features/floryx-07-floating.gif" alt="07 悬浮助手" width="100%" />
    </td>
    <td width="50%" valign="top">
      <strong>08 · 个性化</strong><br />
      切换浅色、深色、跟随系统与界面语言。<br /><br />
      <img src="docs/assets/floryx-features/floryx-08-appearance.gif" alt="08 个性化" width="100%" />
    </td>
  </tr>
</table>

</details>

---

<a id="modules"></a>

## 核心模块

### 模型协议与上下文管理

- **协议接入**：内置 10 家预设服务商模板（ChatGPT、DeepSeek、Gemini、Claude、Qwen、GLM、Kimi、Grok、MiniMax、Doubao）及自定义 OpenAI 兼容端点；支持 Google Gemini 原生 `streamGenerateContent`（`thinkingBudget` / `thinkingLevel` 与签名工具续轮）、Anthropic Claude Messages 与 OpenAI Responses / Chat Completions。
- **联网与命名**：OpenAI、DeepSeek、Gemini、Claude、Grok、通义千问、智谱 GLM 官方接口支持模型按需调用原生联网搜索（后台记忆整理与上下文压缩不启用）；新会话自动命名仅读取首条消息前 1,200 字符，每会话最多请求 1 次，不携带附件与历史对话。
- **检查点压缩**：采用本地 Kotlin 实现的结构化检查点机制（[docs/context-checkpoints.md](docs/context-checkpoints.md)），DeepSeek 适配 1M 上下文与官方余额/缓存命中统计，其他模型默认 24,000 Token 触发压缩、32,000 Token 硬预算；压缩后保留原消息并通过 `read_task_history` 回读原始证据。
- **附件解析**：图片（JPG / PNG / WebP）去 EXIF 后缩至最长边 <= 2048 px、<= 2 MiB（原图上限 20 MiB，保留最近 5 轮视觉追问）；文档（TXT / Markdown / CSV / JSON / 文字型 PDF / DOCX / XLSX / PPTX / ODT / ODS / ODP）单文件提取上限 80,000 字符，首轮注入 6,000 字符预览并通过 `read_attachment` 分页读取（[docs/attachments.md](docs/attachments.md)）。

### 屏幕感知与设备操控

- **页面观测**：优先通过 `AccessibilityService` 读取控件树（支持局部作用域与长文本提取）；对自绘视图或无稳定控件 ID 的界面调用多模态视觉理解（Android 11+ 无障碍截屏，Android 14+ 独立窗口截屏，编码受 `ScreenshotOutputStream` 4 MiB 硬上限约束）。
- **定位与交互**：两阶段视觉点击（全局选区粗筛 -> 局部裁剪重验 -> 点击/长按）；目标驱动自适应滚动（边缘微调与过冲回调）；支持语义点击、光标/选区编辑、聚焦粘贴、拖拽与滑块设值。
- **权限通道**：支持 Shizuku（免 Root，AIDL `13.1.5`）与 `libsu`（按需 Root，`6.0.0`），并具备无障碍异常重连与任务恢复门控。

### 用户态 Linux 与 SAF 工作区

- **用户态 Linux**：离线内置 PRoot `5.1.107.98` + Alpine Linux `3.24.2` + `talloc 2.5.0` + `libandroid-shmem 0.7`（`arm64-v8a` / `x86_64`，对齐 16 KB ELF 页大小），无需 Root，内置一键安装 Python、Node.js、npm、Git 与 curl（[docs/terminal.md](docs/terminal.md)）。
- **命令生命周期**：最多 4 条并发命令，单条默认超时 120 s、上限 600 s，输出保留最新 65,536 字符分页读取；分别跟踪进程退出码、进程组清理状态与业务目标核验。
- **SAF 工作区**：按会话绑定手机目录，支持大文件有界只读工具（`workspace_stat` 8 MiB / 非 seek 64 KiB；`workspace_read` 单次 <= 64 KiB / 12,000 字符；`workspace_search` 1-8 MiB / 最多 8 条命中）及执行目录导入导出（`workspace_import` 单文件 <= 20 MiB、单批 <= 64 MiB；`workspace_write` <= 256 KiB）；写回校验 SHA-256，修改已有文件时保留原件并生成带标识副本（[docs/workspace.md](docs/workspace.md)）。

### 多入口交互与定时调度

- **多入口统一**：支持主聊天页（含会话预设、结构化多轮时间线与主动澄清问答面板）、悬浮球（跨应用进度/耗时、高危操作审批与长按答题识屏）、系统默认数字助手（`ACTION_ASSIST` / `VoiceInteractionService`）、快捷设置磁贴与系统文本分享入口。
- **定时任务**：支持在侧边栏「定时任务」或聊天内创建、查询、修改、暂停、恢复及取消一次性与周期任务；适配 Android 12+ 精确闹钟（`SCHEDULE_EXACT_ALARM`）、设备重启/时区变更自恢复、过期超 10 分钟跳过、同计划防并发与最近 200 条运行记录留存（[docs/scheduled-tasks.md](docs/scheduled-tasks.md)）。

> [!WARNING]
> 1. 内置 PRoot 仅提供用户态 Linux 文件系统视图，并非安全沙箱，进程仍在 Floryx 的 Android 应用权限范围内运行。
> 2. 原生语音桥接（`native-voice-bridge`）为实验模块，仅在 Root + LSPosed（Xposed API 102）且宿主为官方签名 `com.vivo.ai.copilot` `6.11.1.1`（`versionCode = 6110101`）的设备上工作，与 vivo / iQOO 官方无隶属关系。

<details>
<summary>实验模块与支持边界详情（原生语音桥接 / 独立副屏 / X-ASR）</summary>

- **原生语音桥接（`native-voice-bridge/`）**：
  - 通过签名校验受保护的 `ContentProvider` 复用系统原生唤醒、语音转写与播报音色，支持口述改口、同会话短跟进、跨应用卡片自动让位与防双助手抢答。
  - 桥接模块（`com.floryx.nativevoicebridge`）与主应用之间强制执行 `PackageManager.SIGNATURE_MATCH` 校验；GitHub Release 附带同证书签名的 `Floryx-VoiceBridge-v1.4.1.apk`。未安装该模块时，外部应用无法调用此端点。完整步骤与兼容性说明见 [docs/native-voice-bridge.md](docs/native-voice-bridge.md)。
- **后台独立副屏执行**：默认关闭的实验特性，需要 Android 15+、Root、Power 模式与无障碍权限，且部分第三方应用不支持副屏渲染。
- **用量与余额看板**：账户余额查询当前仅支持 DeepSeek 官方 API。
- **X-ASR 离线唤醒原型**：仅在显式配置外部 `sherpa-onnx`（`2.0.2`）构建参数时参与 Debug 编译，不包含在默认 Release 正式包中。

</details>

---

<a id="installation"></a>

## 安装与配置

从 [GitHub Releases](https://github.com/vvjee799-tech/Floryx/releases/latest) 获取正式版安装包与校验文件（运行环境要求 Android 8.0 / API 26 及以上；屏幕截图需 Android 11+；内置 Linux 支持 `arm64-v8a` / `x86_64`）：

| 产物 | 包名与说明 | 下载链接 |
| --- | --- | --- |
| `Floryx-v1.4.1.apk` | 正式版主应用（`com.floryx.app`，`v1.4.1 (8)`，Release + R8，普通用户仅需安装此包） | [下载 APK](https://github.com/vvjee799-tech/Floryx/releases/download/v1.4.1/Floryx-v1.4.1.apk) |
| `Floryx-VoiceBridge-v1.4.1.apk` | 实验语音桥接（`com.floryx.nativevoicebridge`，同签名配对，需 Root + LSPosed） | [下载 APK](https://github.com/vvjee799-tech/Floryx/releases/download/v1.4.1/Floryx-VoiceBridge-v1.4.1.apk) |
| `SHA256SUMS.txt` | 正式版 APK 校验摘要 | [查看校验文件](https://github.com/vvjee799-tech/Floryx/releases/download/v1.4.1/SHA256SUMS.txt) |

> [!NOTE]
> 已安装 `v1.0.0 - v1.4.0`（`com.floryx.app`）的用户可直接覆盖升级并保留本地对话、模型配置与权限授权；若此前使用的是早期 `com.flowchat.app` 或 `.debug` 测试包，因包名不同会共存安装、互不覆盖。

### 初始化步骤

1. **配置模型服务商**：打开「侧边栏 -> 设置 -> 服务商」，选择预设服务商或自定义兼容接口，填入 API Key 并勾选可用模型。
2. **按需授予设备与悬浮权限**：如需操作手机界面，在「设置 -> 手机操作」开启无障碍服务并连接 Shizuku（免 Root）或授予 Root；如需跨应用进度条、后台浮窗审批或长按答题识屏，在「设置 -> 浮窗助手」开启悬浮窗权限。
3. **可选初始化终端与工作区**：在「设置 -> 命令行环境」初始化 Alpine Linux 并安装开发工具链；在「设置 -> 工作区」通过 SAF 授权手机文件夹。

> [!TIP]
> 仅使用纯文本对话、附件解析与内置 Linux 脚本处理时，无需开启无障碍、Shizuku/Root 或悬浮窗权限。

---

<a id="security"></a>

## 安全边界

- **凭据加密**：API Key 通过 Android Keystore 硬件加密存储（`KeystoreApiKeyStore`），不向开发者服务器或第三方遥测发送数据。
- **敏感界面阻断**：锁屏密码框、支付确认页、验证码输入及标记 `FLAG_SECURE` 的窗口禁止截屏与自动化交互。
- **显式授权与停止控制**：Android 系统命令默认关闭，开启后按任务粒度弹出确认卡片；运行中的任务与命令通过主界面、悬浮窗或通知栏的显式停止控件终止（切回前台或被动外部触碰不会误中断执行）。
- **漏洞披露**：安全策略与私密上报流程见 [SECURITY.md](SECURITY.md)。

<details>
<summary>本地数据存储、云备份与换机迁移范围</summary>

- **本地存储**：对话记录、任务检查点与用量统计保存在本机 Room 数据库（`FlowChatDatabase` v20）；摘要记忆、图片附件与工作区副本存储在应用私有目录（`files/terminal/workspaces/<conversation-id>`、`files/workspace-transfers`）。
- **系统云备份**：仅包含语言和外观设置，不包含对话、附件与 API Key。
- **设备直连迁移（换机）**：
  - Android 9 及以上受支持的设备直连迁移传输对话、附件和工作区数据，排除 API 密钥与摘要记忆。
  - Android 8.0 / 8.1 的系统换机传输仅包含语言和外观设置。

</details>

---

<a id="build"></a>

## 本地构建

| 层级 | 组件与版本 |
| --- | --- |
| 语言与界面 | Kotlin `2.0.21`, Jetpack Compose (BOM `2024.10.00`), Material 3 |
| 依赖注入与存储 | Hilt `2.52`, Room `2.6.1` (`FlowChatDatabase` v20), DataStore Preferences `1.1.1` |
| 网络与序列化 | Ktor `2.3.12` (CIO / OkHttp), Kotlinx Serialization `1.7.3`, SSE |
| 系统桥接与运行时 | AccessibilityService, Shizuku `13.1.5`, libsu `6.0.0`, PRoot `5.1.107.98`, Alpine `3.24.2` |
| 测试与静态检查 | 181 个本地单元测试文件（1,277 项 `@Test` 用例）, Android Lint + [tools/check_lint_delta.py](tools/check_lint_delta.py) |

构建环境要求 **JDK 21** 与 **Android SDK 35**（在 `local.properties` 配置 `sdk.dir` 或设置 `ANDROID_HOME`）：

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug :app:lintRelease
python tools/check_lint_delta.py
.\gradlew.bat :app:assembleDebug
```

<details>
<summary>正式 Release 构建、签名配置与运行时资产校验</summary>

正式 Release 构建需要在仓库根目录创建本地 `keystore.properties`（已被 `.gitignore` 忽略，禁止提交）：

```properties
storeFile=/path/to/floryx-release.jks
storePassword=<store-password>
keyAlias=<key-alias>
keyPassword=<key-password>
```

执行发布流水线脚本（依次完成单元测试、Release Lint、R8 构建、`apksigner` / `aapt` 校验及语音桥接模块同签名构建，输出至 `build/releases/<version>/`）：

```powershell
.\scripts\build-release.ps1
```

调试原生语音桥接模块（生成同签名 `app-debug.apk` 与 `native-voice-bridge` Debug APK）：

```powershell
.\gradlew.bat :app:assembleDebug :native-voice-bridge:assembleDebug -PnativeVoiceBridge=true -PnativeVoiceRealRuntime=true
```

本地校验并恢复锁定的内置 Linux 运行时资产（清单位于 `app/src/main/assets/terminal/runtime-manifest.json`）：

```powershell
python tools/prepare_terminal_runtime.py --download-dir <download-dir>
```

完整发布清单与 GitHub Release 流程见 [docs/releasing.md](docs/releasing.md)。

</details>

---

<a id="docs"></a>

## 文档索引

| 文档 | 内容范围 |
| --- | --- |
| [docs/terminal.md](docs/terminal.md) | 内置 Alpine Linux 运行时、命令通道与工具接口 |
| [docs/workspace.md](docs/workspace.md) | SAF 手机文件夹工作区、有界读写与冲突保护 |
| [docs/context-checkpoints.md](docs/context-checkpoints.md) | 会话检查点结构、窗口预算与 `read_task_history` |
| [docs/attachments.md](docs/attachments.md) | 图片压缩规范、文档提取上限与分页读取 |
| [docs/memory.md](docs/memory.md) | 本地摘要式跨会话记忆机制 |
| [docs/scheduled-tasks.md](docs/scheduled-tasks.md) | 定时任务创建、调度约束与验收检查项 |
| [docs/native-voice-bridge.md](docs/native-voice-bridge.md) | 原生语音接管实验模块兼容性与配对编译指南 |
| [docs/releasing.md](docs/releasing.md) | 正式版签名、R8 构建、校验与 GitHub Release 流程 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更记录 |

---

## 反馈、协议与致谢

- **问题追踪**：[GitHub Issues](https://github.com/vvjee799-tech/Floryx/issues)
- **邮件联系**：[`annyw333@gmail.com`](mailto:annyw333@gmail.com)
- **开源协议**：基于 [MIT License](LICENSE) 开源；第三方组件与 GPL/LGPL 源码声明见 [NOTICE](NOTICE) 与 [app/src/main/assets/terminal/NOTICE.md](app/src/main/assets/terminal/NOTICE.md)

> [!NOTE]
> 提交缺陷报告时请附带设备型号、Android 版本、复现步骤与关键现象；安全漏洞请勿公开提交 Issue，请参阅 [SECURITY.md](SECURITY.md)。

<details>
<summary>上游项目参考与致谢</summary>

- [OpenAI Codex](https://github.com/openai/codex)：任务检查点与长对话滑动压缩机制参考
- [Operit](https://github.com/AAswordman/Operit)：基于 PRoot 的 Android Linux 环境分层与原生资产打包参考
- [Roubao](https://github.com/Turbo1123/roubao)：Android 端侧设备自动化设计参考
- [Shizuku](https://github.com/RikkaApps/Shizuku) & [libsu](https://github.com/topjohnwu/libsu)：免 Root / Root 系统通道基础库

</details>
