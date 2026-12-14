# 更新日志 (Changelog)

本项目遵循[语义化版本规范](https://semver.org/lang/zh-CN/)。

## [1.4.0] - 2026-12-15

新增定时任务调度与聊天内自然语言安排任务能力，新增新会话后台自动命名与侧边栏标题扫光揭示动效，并补充定时任务使用与验收说明文档。

### 新增与优化 (Added & Improved)

- **定时任务（侧边栏 + 聊天内全流程支持）**：
  - 侧边栏新增「定时任务」页面：提供周视图日期条（圆点标记当天计划或运行记录）、底部一句话自然语言创建、手动表单创建、「全部任务」管理与运行历史记录页。
  - 支持在普通聊天中直接安排、查询、修改、暂停、恢复或取消定时任务：明确的短时延迟与列表查询本地即时处理，复杂周期任务由模型调用定时任务工具并在保存/修改前弹出确认框（同步适配悬浮球确认面板）。
  - 聊天消息内嵌定时任务卡片：展示任务计划与最近一次运行状态，支持卡片内直接编辑、取消或点击「查看会话」直达执行结果。
  - 可靠调度与自恢复：支持 Android 12+ 精确闹钟授权引导（`SCHEDULE_EXACT_ALARM`），并在设备重启、修改时间/时区及应用覆盖升级后自动恢复调度；支持跳过本次与撤销、立即运行/重跑、超时跳过、防同计划并发及最近 200 条运行记录留存。
- **会话自动命名与侧边栏标题动效**：
  - 普通新会话先以首句作为临时标题，随后由当前模型在后台基于首条消息（最多前 1200 个字符，不发送附件与历史对话，单会话最多请求一次）提炼简洁标题；生成失败保留首句，手动重命名后以手动标题为准。
  - 侧边栏历史列表新增标题更新时的柔光扫过揭示动效。
- **文档更新**：
  - 新增定时任务说明文档 [docs/scheduled-tasks.md](docs/scheduled-tasks.md)，并在 `README.md` 中补充会话自动命名与定时任务介绍及最新下载链接。

## [1.3.0] - 2026-12-13

新增模型原生联网搜索与 AI 主动澄清问答面板，升级流式输出与思考强度滑块交互体验，将设置页核心开关升级为方形拉丝金属样式，并调整全新安装默认浅色主题与开关全关基线。

### 新增与优化 (Added & Improved)

- **模型原生联网搜索**：默认由模型按需触发原生搜索（适配 OpenAI、DeepSeek、Gemini、Claude、Grok、通义千问与智谱 GLM 官方接口），支持引用来源解析与展示；后台记忆整理和上下文压缩不启用搜索。
- **AI 主动澄清问答面板**：支持在任务执行前或关键决策处弹出结构化问答面板（单选、多选、自定义文本补充、草稿保存与稍后回答）。
- **流式输出与时间线动效升级**：新增 `StreamMotion`、`TimelineRow` 与工具执行动效，并将思考程度调节升级为顺滑滑块 `ThinkingSlider`。
- **设置页交互与视觉升级**：
  - 将「清空内置提示词」更名为更直观的「无审查模式」。
  - 将「悬浮球」「答题模式」「用量与余额」「无审查模式」开关升级为 48×28 dp 方形凹槽轨道与拉丝金属质感滑块（取消果冻拉伸形变，改为 160 ms 刚性平推）。
  - 新增「反馈」入口与邮件反馈弹窗。
- **全新安装基线调整与覆盖兼容**：全新安装默认采用**浅色模式**且所有全局开关默认**关闭**；老版本覆盖安装时完整保留已有配置与未改动的旧版默认状态。
- **浮窗通知与统计细节优化**：精简浮窗服务通知表现，并补充 DeepSeek 缓存命中率统计。

## [1.2.0] - 2026-12-09

焕新开屏与空白页品牌视觉及正俯视三维弧长花苞绽开动效，新增会话预设方案与默认预设融合管理，并升级结构化多轮时间线、Codex 风格折叠输出及前台返回稳定性优化。

### 新增与优化 (Added & Improved)

- **开屏与空白页视觉焕新**：采用仓库品牌同色 `Floryx` 字标（浅色 `#345644` / 深色 `#E5E9D9`）与无小字极简构图，并同步 [BloomEmptyChatImprint](app/src/main/java/com/flowchat/app/presentation/BloomSplashContent.kt) 空白对话页「温润印记」保持无缝落位；重写 [BloomSplashMotion.kt](app/src/main/java/com/flowchat/app/presentation/BloomSplashMotion.kt) 与花瓣绘制逻辑为正俯视三维弧长展瓣花苞动效（花苞与字标同步浮现，六瓣自花苞态按顺时针依次逐瓣舒展，辅以随高度消散的柔淡纸面阴影，零穿模并最终落回扁平暖纸花朵）。
- **会话预设方案与默认预设融合（数据库 v17 → v19）**：新增可复用会话预设（名称、助手昵称、头像显示与自定义头像、系统提示词、最大输出 Token 等，附 Room 增量迁移 `MIGRATION_17_18` 与 `MIGRATION_18_19`），支持胶囊拖动排序、拖入「默认」液体融合、双击弹出与一键管理删除。
- **结构化多轮时间线与 Codex 风格折叠输出（数据库 v19 → v20）**：新增 `MessageBlock` 结构化消息块与 Room 增量迁移 `MIGRATION_19_20`，工具调用采用自然语义化摘要；参考 Codex 优化回复节奏（先开场说明、再分批执行与阶段反馈），自动将两段正文间夹杂的多轮思考与工具步骤折叠为单行 `ActivityGroupRow`（默认收起并显示最后一次操作，点击可展开查看完整过程），中间阶段回复改用清晰正文样式呈现。
- **任务执行与停止体验优化**：修复操作手机或执行命令期间切回 Floryx 前台（及悬浮球 `ACTION_OUTSIDE` 外部触碰）自动中断任务的问题；移除手动停止或意外暂停时追加的系统性提示文本及聊天页底部的「继续任务 / 结束任务」恢复按钮，同时避免暂停或预算耗尽状态下阻塞后续发送消息与识屏。
- **设置项精简**：将行为规范选项整理为更直观的「清空内置提示词」。

## [1.1.1] - 2026-12-07

修复右侧悬浮球进入闲置靠边时的外弹闪烁问题，并在设置页新增版本信息展示；同步优化聊天列表滚动体验、设备自动化自适应滚动与观测校验，并精简助手回复策略。

### 新增与优化 (Added & Improved)

- **设置页「关于」版本信息**：在设置页面偏好分组底部新增「关于」信息行，直接显示当前应用版本号与构建号（`v1.1.1 (4)`）。
- **聊天列表滚动与键盘适配**：优化 [MessageList.kt](app/src/main/java/com/flowchat/app/presentation/chat/MessageList.kt) 滚动锚定与输入法弹出高度联动逻辑，并新增 `MessageListScrollTest` 覆盖。
- **回复策略精简**：移除 [ReplyPolicy.kt](app/src/main/java/com/flowchat/app/domain/chat/ReplyPolicy.kt) 中机械化的工具调用前导提示模板，使回复表达更自然。

### 修复与强化 (Fixed & Hardened)

- **修复右侧悬浮球闲置靠边外弹问题**：移除 [FloatingAssistantService.kt](app/src/main/java/com/flowchat/app/presentation/overlay/FloatingAssistantService.kt) 中闲置贴边后的窗口缩窄切换，折叠态窗口固定保持 `52dp` 仅做视觉形变，彻底消除右侧窗口缩窄与原点位移不同步导致的往外弹跳与闪烁。
- **设备自动化滚动与屏幕观测增强**：强化 `AdaptiveScrollController`、`ScreenReadinessWaiter`、`ScrollObservationVerifier` 与 `DeviceSnapshotGuard` 对屏幕就绪等待、自适应滚动与快照防误判的处理。

## [1.1.0] - 2026-12-07

围绕「花息」品牌视觉统一思考与交互动效，重塑正圆与边缘自动吸附/闲置内嵌悬浮球交互；大幅压低新会话初始上下文占用，新增按需行为规范开关与「完全权限」无限制执行模式，并强化工作区写入保护、系统备份隐私边界、任务恢复守卫与语音桥接体验。

### 新增与优化 (Added & Improved)

- **花息（Bloom）思考与交互动效体系**
  - 新增共享 Compose 动效组件 [BloomMotion.kt](app/src/main/java/com/flowchat/app/presentation/common/BloomMotion.kt)，复用开屏同源六瓣花贝塞尔轮廓与深浅两套纸墨色板：等待首字时呈错峰六瓣呼吸，深度思考与工具执行时缓慢旋转呼吸，思考完成后轻柔收束为静谧鼠尾草绿花蕊并停止后台动画。
  - 工具执行状态支持完成绿芯弹勾、失败轻微横颤警示与取消中性空心环；流式生成期间底部停止键外缘附带极细暖陶土呼吸环。
  - 思考过程、工具详情与处理活动面板接入 `AnimatedVisibility` 平滑展开/收起与箭头旋转过渡，并在推理正文左侧绘制细引文线；助手消息复制后平滑切换为鼠尾草绿对勾并展开「已复制」轻提示。
- **正圆「`f`」流光悬浮球与边缘自动吸附、闲置月牙耳片**
  - 移除原有竖向胶囊与椭圆形指示长标，升级为 `44dp` 正圆悬浮球；运行/截屏中由外圈暖陶土—暖杏色环形流光旋转呼吸，居中斜体「`f`」保持静止并随任务状态散发柔和光晕（待命绿、运行陶土、完成绿晕收敛、异常暖红）。
  - 支持自由二维拖动，松手自动平滑吸附至较近的屏幕左/右边缘并保留 `8dp` 呼吸间距，持久化停靠侧与高度并在横竖屏切换时保持对齐。
  - 闲置 `3 秒` 后自动平滑变形并贴边内嵌为 `24dp × 48dp` 外平内圆月牙耳片（同步裁窄悬浮窗宽度以防误挡邻近点击），轻点耳片先滑出唤醒为完整正圆、再点展开面板，拖出或任务进入运行/异常状态时自动滑出恢复。
- **全应用克制轻量按压反馈**
  - 引入 [NativePressFeedback.kt](app/src/main/java/com/flowchat/app/presentation/common/NativePressFeedback.kt) 并统一聊天、设置、服务商、跨应用分享页与系统助手面板的 `pressFade` / `roundedPress` 轻量按压手感。
- **新会话初始上下文大幅瘦身与按需能力控制**
  - 去重并精简系统提示词（`ReplyPolicy`、`NaturalToolUseInstruction`）与设备、终端、工作区工具定义及 Schema 描述，在保留完整安全守卫与参数约束的前提下，将全量能力开启场景的新会话估算基线由约 22.0k 降至约 12.4k。
  - 改为按条件挂载空会话暂不需要的工具：`read_attachment` 仅在存在文本附件时挂载，`read_task_history` 仅在存在检查点时挂载，`task_effect_save_calendar_event` 与 `verify_task_effect` 仅在满足对应条件时挂载。
  - 在设置页新增 **「行为规范约束」** 开关（默认关闭），用户可按需控制是否向会话注入内置 `ReplyPolicy.instructions` 行为纪律约束，并上调非 DeepSeek 模型的默认上下文窗口预算至 `softTokens = 48_000 / hardTokens = 64_000 / batchTokens = 32_000`。
- **「完全权限」模式解除运行期步数与停滞限制**
  - 保留「请求审批」下原有安全与防失控守卫，在聊天选项切换至 **「完全权限」**（`ExecutionPermissionMode.FullAccess`）后解除任务工具/模型调用次数、执行时长、累计 Token 预算、阶段上限、连续无进展停滞保护、只读观测重复失败拦截及 30 秒屏幕等待预算限制（同时保留密码/支付/`FLAG_SECURE` 敏感屏拦截与随时手动停止）。

### 修复与强化 (Fixed & Hardened)

- **SAF 手机工作区防重复写入与删除保护**
  - [WorkspaceEngine](app/src/main/java/com/flowchat/app/data/workspace/WorkspaceEngine.kt) 在写入 SAF 文件夹前先持久化目标路径与 `stagingId`，避免异常中断重试时生成额外重复副本；修改已有文件保留原件写副本，删除会话前校验未保存成果并支持先保存再删除。
- **修复命令与工作区模式默认预算过低及上下文前置问题**
  - 修复未注入初始行为规范且未设置自定义系统提示词时，`WorkspaceToolDefinitions.withContext` 未能正确前置工作区上下文的问题；将 `TaskExecutionBudgetLimits.commandCompatible()` 默认预算从 `160 次 / 30 分钟` 提升至与通用默认一致的 `240 次 / 60 分钟`。
- **系统云备份与设备直连迁移隐私收紧**
  - 更新备份规则，系统云备份仅包含语言与外观设置（`app_appearance.xml`、`flowchat_settings.xml`）；Android 9+ 设备直连换机可迁移会话与工作区数据，同时严格排除 API 密钥与摘要记忆。
- **任务恢复守卫与语音模型解析统一**
  - [TaskRecoveryGate](app/src/main/java/com/flowchat/app/domain/chat/TaskRunMetadata.kt) 新增 UI 目标指纹比对，存在未确认旧操作时允许独立无冲突的新目标继续推进；新建会话缺少可用模型时给出明确引导弹窗。
  - 统一原生语音桥接与主应用的模型回退逻辑（[AssistantConfiguration](app/src/main/java/com/flowchat/app/domain/assistant/AssistantConfiguration.kt)），并在小 V 响应卡片中展示实际使用的模型名称与具体错误原因。

## [1.0.1] - 2026-11-27

正式为 Release 版本接入受同签名校验保护的「蓝心小 V」原生语音桥接能力，并同步随 Release 提供配对签名桥接模块安装包。

### 新增 (Added)

- **正式版原生语音桥接支持与配对分发**
  - 在正式版主应用 `com.floryx.app` 中集成受 `PackageManager.SIGNATURE_MATCH` 与原版宿主校验保护的 `NativeVoiceProvider`，用户无需再自行编译 Debug 包即可配对使用。
  - 在 GitHub Release 随主包同步分发同一张正式发布证书签名的可选实验模块 `Floryx-VoiceBridge-v1.0.1.apk`（`com.floryx.nativevoicebridge`）。
  - 语音桥接模块（`VoiceBridgeWire`、`XiaovRelayClient`、`NativeVoiceBridge`）支持自动解析宿主包名，优先绑定同签名正式版 `com.floryx.app`，并继续兼容调试版 `com.floryx.app.debug`。
- **面向对象/自绘界面输入框的安全中文粘贴（`paste_focused_text`）**
  - 新增聚焦输入框安全剪贴板粘贴通道，兼容微信等不向无障碍暴露 `SET_TEXT` 的自绘/Opaque 输入框，直接支持中文、Emoji 与超长文本；沿用密码、支付与 `FLAG_SECURE` 拦截并通过视觉画面复核结果。

### 修复 (Fixed)

- **修复语音桥接未显式保存助手模型偏好时的失败提示**
  - 修复用户在服务商设置或常规对话中已配好服务商与模型、但未在聊天底部切换列表重选过模型时，唤醒小 V 提示「任务未能完成，请重试」的问题；当独立助手模型偏好为空（或原选择指向已删除服务商）时，按顺序自动回退到最近未归档对话的模型或已启用、校验合法且配置了 API Key 的服务商默认模型（同时继续尊重用户显式关闭服务商的设置）。
- **修复自动化任务打开 Floryx 自身导致的中断及命令行探测输入问题**
  - 在 `open_app` 底层拒绝启动 Floryx 自身包名，避免在跨应用执行中误切回前台触发“切回即暂停”而意外中断任务。
  - 在 `AndroidUiCommandPolicy` 中拦截裸 `input text` / `input keyevent` / `input keycombination` 命令，并强化提示约束，避免模型向真实聊天输入框写入探测占位文字。

### 构建与发布 (Build & Verification)

- 升级 [scripts/build-release.ps1](scripts/build-release.ps1) 与发布指南，自动连带构建、R8/证书同签核验与产出配对的 `Floryx-v<version>.apk` 与 `Floryx-VoiceBridge-v<version>.apk`，并在 `SHA256SUMS.txt` 中列出双份文件校验和。

## [1.0.0] - 2026-11-27

Floryx 首个正式发布版本。正式启用全新应用包名 **`com.floryx.app`** 与独立正式签名密钥，全面整理并收敛早期内部迭代，提供稳定、完整、开箱即用的 Android 端侧自主多模态 AI 智能体体验。

### 核心特性 (Added)

- **多模型对话与上下文治理**
  - 内置 ChatGPT、DeepSeek、Gemini、Claude、Qwen、GLM、Kimi、Grok、MiniMax、Doubao 共 10 家预设服务商及自定义 OpenAI 兼容接口支持，支持模型列表拉取、会话可选模型过滤与思考程度控制。
  - 原生对接 Google Gemini `streamGenerateContent` 接口，支持思考预算（`thinkingBudget` / `thinkingLevel`）与签名上下文工具续轮。
  - 适配 DeepSeek 1M 长上下文窗口与预算预留，提供 DeepSeek 官方账户余额实时查询与请求级 Token 用量看板。
  - 实现持久化任务检查点与语义历史压缩，支持中断恢复、原始证据回读（`read_task_history`）、独立本地摘要记忆，以及图片与 TXT / PDF / DOCX / XLSX / PPTX / ODT 附件解析。
- **端侧屏幕理解与自主手机操作**
  - 结合无障碍 UI 树解析（支持局部根作用域与长文档正文直读）与 Android 11+/14+ 屏幕画面截取，在自绘与非标准界面下自动协同视觉模型。
  - 提供两阶段高精度视觉点击（`tap_visual_target`）、语义目标重获取点击（`tap_ui_target`）、目标驱动自适应滚动（接近目标微调、过冲自动回调）、文本精确选区编辑、拖拽及滑块设值。
  - 支持 Shizuku（免 Root）与按需绑定 Root（libsu）双通道，具备无障碍异常自动重连与状态守卫。
- **内置 Linux 终端与 SAF 手机工作区**
  - 内置免 Root PRoot 5.1 + Alpine Linux 3.24.2 运行时（ARM64-v8a / x86_64，16 KB ELF 对齐），支持一键安装 Python、Node.js、npm、Git 与 curl（含镜像源回退）。
  - 基于 Android SAF 挂载手机本地文件夹，支持大文件字节范围有界读取、流式结构扫描、字面内容搜索、SHA-256 写回校验与冲突副本保留。
  - 完善命令生命周期与进程组清理验证，分离退出码、资源释放与业务完成语义，提供只读恢复守卫避免误拦常规排查。
- **多入口交互与焕新界面**
  - 采用全新浅/深色纸感主题与 100% Jetpack Compose 界面，包含「花开成形」启动动画、新版左侧抽屉、置顶/归档/重命名/Markdown 导出及紧凑任务状态面板。
  - 提供跨应用悬浮球与浮窗助手：支持后台操作进度展示、高危命令浮窗免切回确认，以及长按悬浮球触发「答题模式」在屏幕顶部实时流式展示结果。
  - 支持系统默认数字助手入口、快捷设置磁贴、跨应用「分享给 Floryx / 交给 Floryx」文本入口及后台任务前台保活。

### 安全与隐私 (Security)

- API Key 使用 Android Keystore 硬件加密保存，聊天历史、检查点与记忆均本地存储于 Room SQLite（Version 17），无任何私有遥测上报。
- 锁屏密码、支付确认、验证码与 `FLAG_SECURE` 受保护窗口在底层严格阻断截屏与自动化交互；切回 Floryx 主页面立即暂停手机操作。
- 后台高权限命令按任务请求确认，拒绝或停止后立即取消进程组并校验释放状态。

### 已知限制与实验功能 (Known Limitations)

- 「后台执行」独立副屏模式默认关闭，为实验特性，需 Android 15+、Root、Power 模式与无障碍权限，且部分应用不支持副屏显示。
- 账户余额与用量看板目前仅支持 DeepSeek 官方 API。
- 内置 Linux 终端仅支持 `arm64-v8a` 与 `x86_64` 设备。
- X-ASR 本地唤醒原型与 `native-voice-bridge`（替代 vivo 蓝心小 V 的 Xposed 实验桥接模块）仅随源码提供，不包含在默认 Release 正式安装包中；详见 [原生语音接管说明](docs/native-voice-bridge.md)。
