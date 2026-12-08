# 项目交接文档 (CONTEXT.md)

> **给 AI 的强制指令**：
> 1. **禁止全盘扫描项目**。先阅读本文件，仅根据下方列出的“当前涉及文件”按需读取代码。
> 2. 忽略 `build/`、`app/build/`、`.gradle/`、`.kotlin/`、`.codex-attachments/` 等构建、缓存与附件目录。
> 3. 修改代码前，先确认是否违反下方的“核心约束”（另见根目录 `AGENTS.md`，代码基线已同步至 v2.33.5）。

---

## 1. 项目概况与技术栈
* **项目名称**：ZERO（包名 `com.zero.todo`）
* **当前发布版本**：`v2.33.5`（`versionCode = 112`，Room **12**，备份 **v10**）。
* **核心定位**：为“强迫症 × 拖延症”打造的原生 Android 双态待办仪器 —— `NOW`（执行：单卡跑道/多执行主题）⇄ `VAULT`（整理库：无限目录树、日历、矩阵、标签、回收站、搜索），外加 30 秒闪电清仓、地点提醒、AI 智能提取/拆解。
* **技术栈**：Kotlin + Jetpack Compose + Material 3 Adaptive、Hilt、Room（KSP）、Google Maps SDK 与 Mapbox Maps SDK（ATLAS 主题）、Google Play Services Geofencing、Robolectric 单元测试。`compileSdk = 35`，`minSdk = 26`。
* **运行/构建命令**（本机默认 PATH 无 java，必须加前缀）：
  ```bash
  JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew testDebugUnitTest assembleRelease \
    --no-daemon --max-workers=4 -Dorg.gradle.jvmargs="-Xmx4096m -XX:MaxMetaspaceSize=1024m"
  ```
  * v2.19.0 完整构建约 14 分钟，含 Mapbox SDK、R8 和资源压缩。发布构建使用 `--no-daemon` 和 4G 堆。
  * v2.33.0 发布提交为 `1cc8205`（CI 修复 `ba773b9`，云端迁移与推送定时 `2eba48f`，App Labs `ba77cf4`，Web `8a58489a70b48872`；Supabase 迁移 `20261206000100_v233_all_features.sql` 与 Vercel 6 项环境变量已生效）；v2.30.0 提交为 `d5c6666`（App Labs `d068898`，Web `zero2do-b185d482f80cc77b`；Supabase 迁移 `20261204000100_calendar_events_sync.sql` 已在线执行）；v2.29.0 提交为 `0eb51bc`（App Labs `e51901c`，Web `zero2do-f876c6fc5183714d`，CI `#46722846483` 全绿；`20261202010000_realtime_signals_and_lww_merge.sql` RLS 生效）；v2.28.0 提交为 `6d525e9`。
  * Android SDK：`/Users/wushengyin/Library/Android/sdk`。

## 2. 核心目录与关键文件（无需扫盘，直接定位）
根路径：`app/src/main/java/com/zero/todo/`
* **入口 / 外壳**：
  * `feature/main/ZeroAppRoot.kt`（根 Composable、主题、状态栏图标明暗、回调汇总 `ZeroShellCallbacks`）
  * `feature/main/ZeroAdaptiveShell.kt`（直板/折叠屏/平板三档自适应布局、快捷键）
  * `feature/main/MainViewModel.kt`（全局状态与几乎所有业务操作入口，含 10 步 `UndoHistory` 栈，体量很大，请按函数名定位读取）
* **数据模型 / 状态管理**：
  * `domain/model/TaskItem.kt`（`TaskItem`、`TagItem`、`TagPlace`、`PlaceTriggerMode`、`FocusMode`）、`domain/model/TaskPlacement.kt`（`FolderPlacementChange`、`TagPlacementChange`、`BatchUndoChange` 等精确反向撤销快照）、`domain/model/CalendarWeekStart.kt`、`domain/model/CalendarEvent.kt`
  * `data/local/ZeroDatabase.kt`（Room **`version = 12`**，`MIGRATION_1_2`..`MIGRATION_11_12`）
  * `data/local/DatabaseModule.kt`（Hilt 注册迁移）、`data/local/entity/`（含 `CalendarEventEntity`、`TaskFileEntity`、`TaskTemplateEntity`、`SyncedPreferenceEntity`、`TaskCommentEntity`）、`data/local/dao/WorkspaceExtraDao.kt`、`data/repository/`（`TaskRepository(Impl)`、`CalendarEventRepository(Impl)`、`EntityMappers.kt`）
  * `data/backup/ZeroBackupManager.kt`（JSON 备份 `CURRENT_SCHEMA_VERSION = 10`，支持恢复 v1–v10）、`data/backup/WebDavAutoBackupWorker.kt`、`data/backup/WebDavWorkspace.kt`（按账号或访客身份保存凭据、调度及校验后台备份）
  * `data/ai/`（AI 提供方调用）、`data/preferences/`（设置存储）
  * Serverless 端点（Vercel `api/`）：`api/calendar-feed.mjs`、`api/_lib/ics-feed.mjs`、`api/push-dispatch.mjs`、`api/_lib/web-push.mjs`（零依赖 Node VAPID + RFC 8291 加密）与 Supabase 迁移 `supabase/migrations/20261206000100_v233_all_features.sql`
  * Android 任务附件读取与回归：`core/common/TaskFileHelper.kt`、`data/local/dao/WorkspaceExtraDao.kt`、`data/repository/TaskRepositoryImpl.kt`、`TaskFileHelperTest.kt`、`ZeroBackupManagerTest.kt`。
* **核心 UI / 页面**：
  * 执行页：`feature/execute/ExecuteHostScreen.kt`（主题切换宿主）、`MonolithThemeView.kt`、`RunwayThemeView.kt`、`AtlasThemeView.kt`（3D 地图主题，含 GroundOverlay 高斯渐变光晕 + 60fps `AtlasSpatialMotionOverlay`）、`AtlasMapStyles.kt`、`AtlasQuestBuilder.kt`
  * 整理库：`feature/tasklist/`（`TaskListPane`、`QuickInputCapsule`、`AntiMisclickTaskCard`、`UndoCapsule`）、`feature/folder/`（`FolderTreePanel`、`TagPlaceConfigDialog` 地点标签配置与 Google Places 实时联想）、`feature/taskdetail/TaskDetailPane.kt`、`feature/calendar/`（`CalendarPane`、`CalendarEventEditorDialog` 含 Google Places 自动补全、`GoogleCalendarIntegration`）、`feature/matrix/`、`feature/trash/`、Web 精确撤销栈 `web/src/undo.mjs`
  * 日程移动：`data/calendar/DeviceCalendarMove.kt`、`data/calendar/GoogleCalendarSource.kt`、`data/repository/CalendarEventRepositoryImpl.kt`、`feature/calendar/CalendarEventEditorDialog.kt`、`web/src/dialogs.mjs`、`web/src/model.mjs`。
  * 分期提醒：`core/common/InstallmentReminder.kt`、`data/repository/TaskRepositoryImpl.kt`、`web/src/installments.mjs`、`web/src/model.mjs`。
  * 清单：`feature/taskdetail/TaskChecklistSection.kt`、`TaskMarkdown.kt`、`web/src/checklist.mjs`（数量、批量添加、调整顺序、复制和复用）。
  * 其他：`feature/triage/TriageDeckOverlay.kt`（30s 清仓）、`feature/ai/AiAssistantDialogs.kt`（AI 智能提取/拆解）、`feature/focus/`、`feature/settings/SettingsOverlay.kt`、`widget/`（桌面小组件）
  * 设计系统：`core/designsystem/`（`ZeroColors.kt`、`ZeroHaptics.kt`、`ZeroTheme.kt` 等）
  * 地理围栏与地点搜索：`core/geofence/GeofenceSyncController.kt`、`core/geofence/GooglePlacesSearch.kt`、`core/geofence/PlaceSearchEngine.kt`、`core/geofence/AmapPlaceSearch.kt`、`core/geofence/ZeroGeofenceReceiver.kt`
  * 本地 NLP 快速输入解析：`core/nlp/`；日期/重复格式化：`core/common/`
* **配置文件**：
  * `app/build.gradle.kts`（版本号、签名和地图 SDK。Google `MAPS_API_KEY`、可选高德 `AMAP_API_KEY` 由本地配置或环境变量提供）
  * `app/schemas/com.zero.todo.data.local.ZeroDatabase/*.json`（Room 导出 schema，最新 `12.json`）
  * 资源：`app/src/main/res/values{,-zh,-ja,-ko}/strings.xml`
* **测试**：`app/src/test/java/com/zero/todo/`（含 `LocalizationCompletenessTest`、`MainViewModelStateTest`、`core/geofence/PlaceGeofenceTest.kt`）

## 3. 已完成功能（默认不要改动）
* [x] **v2.33.5 全局结构移动与批量操作同步安全撤销**：Android 与 Web / iOS PWA 统一覆盖侧边栏文件夹/标签拖拽排序与嵌套、单任务/详情移文件夹、Triage 归档移动，以及批量移动/改期/打标签。采用按实体逆向命令与 `web/src/undo.mjs` 按记录 diff 补丁（并发冲突守卫避免覆盖协作者/LWW 云端新改动），保留 10 步 LIFO 撤销历史栈（不随 4.5 秒轻提示超时清空），并支持平板与桌面端 `Ctrl/Cmd+Z` 快捷键（设置页快捷键清单可见），补齐四语提示文案与 `MainViewModelStateTest` / `web/tests/undo-history.test.mjs`。
* [x] **v2.33.4 触控震动反馈四档强度调节**：Android（`ZeroHaptics.kt`、`UserPreferencesRepository.kt`、`SettingsOverlay.kt`）与 Web（`settings-view.mjs`、`model.mjs`、`app.mjs`）新增「关闭 / 轻柔 / 标准 / 强劲」四档强度设置（默认「标准」，提升振幅与时长，切换时即时震动预览，向下兼容旧开关配置），补齐四语文案与 `ZeroHapticsTest` / Web 单测。
* [x] **v2.33.3 第三批复核修复 #09–#14**。Web 推送按设备确认并展开重复日程，私人 ICS 保留本地计划时间和显式提醒。双端保留无日期项目内子任务的相对日期，兼容旧版已保存筛选，批量操作跳过只读项。Web 循环实例可单独移除附加提醒、文件和评论。
* [x] **v2.33.2 第二批复核修复 #07–#08**。Android 选取图片时先读取尺寸，再重新打开文件解码。详情、任务复制、备份与同步快照在同一事务内分段读取附件，兼容旧版已保存的大文件。
* [x] **v2.33.1 第一批复核修复 #01–#06**。Android 按工作区隔离 WebDAV；双端恢复个人备份保留共享分支评论与活动。服务端忽略旧客户端对共享评论的物理删除，重复接受邀请保留当前角色，私人日历订阅支持创建、读取及轮换。Web 推送按账号和浏览器订阅匹配，注册与发送均限制推送服务地址。回归见 `ZeroBackupManagerTest.kt`、`web/tests/workspace-delivery.test.mjs`、`supabase/tests/zero_workspace_backup_and_delivery.sql`。
* [x] **v2.33.0 全量能力补齐（1–12 全部落地 Android + Web / iOS PWA + Supabase + Vercel API）**：
  * **1. 单任务多条提醒**：`TaskItem.extraReminders`（单任务最多 5 条提醒，Room 12 / 备份 v10），Android `ReminderScheduler` 多槽位闹钟、Web 详情 `+` 增删与 `shiftExtraReminders` 改期顺延。
  * **2. Web / iOS PWA 后台 Web Push**：`web/src/sw.js`（`push` / `notificationclick`）+ `web/src/push.mjs` + `api/_lib/web-push.mjs`（零依赖 ES256 VAPID + RFC 8291 `aes128gcm`）+ `api/push-dispatch.mjs` + Supabase `zero_register_push` / `zero_internal_due_pushes`。
  * **3. 任务多图与 PDF/文档附件**：`TaskFileEntity` / `TaskFileHelper.kt`（单文件 `<= 3 MB`、每任务最多 6 个，共享存储于 `task_files/` `FileProvider`），Web 端支持图片缩略图与一键下载。
  * **4. 私人日历 `.ics` 订阅源**：`api/calendar-feed.mjs` + `api/_lib/ics-feed.mjs` + Android/Web 设置「账户与同步」一键复制/重置私密订阅链接（供 Apple 日历、Google 日历、Outlook 订阅）。
  * **5. 偏好、筛选与分期规则跨端云同步**：`SyncedPreferenceEntity` + `SyncedPreferencesCodec.kt` + Web 双向镜像，自动同步周起始日、全天提醒时间、每日容量、隐藏已完成、已保存智能筛选视图及分期系列规则。
  * **6. 任务负责人与「分配给我」视图**：`TaskItem.assigneeId` / `assigneeName`，双端详情快捷「分配给我 (@昵称)」或清除，VAULT 新增「分配给我」智能视图与筛选开关。
  * **7. 协作评论与操作日志 + 未读角标**：`TaskCommentEntity`（用户评论 `COMMENT` + 完成/重开/指派自动操作日志 `ACTIVITY`），支持增删、云端按分支可见性同步及未读动态提示徽章。
  * **8. 协作只读访客角色（Viewer）**：分享邀请与成员管理支持 `editor` / `viewer` 权限切换，Server 端 RLS/RPC 严格拦截只读访客写入，双端呈现「只读（查看权限）」标识并仍允许发表评论。
  * **9. 可复用任务与项目子树模板**：`TaskTemplateBuilder.kt` / `TaskTemplatesDialog.kt` / `web/src/templates.mjs`，一键将含多级子任务/清单/标签的任务保存为模板，套用时按指定开始日期相对平移计划/截止日并重置清单。
  * **10. 长期历史归档（周 / 月 / 按月归档）与深度搜索摘录**：`WeeklyReviewDialog` / `weeklyView` 新增「本月」「归档」三标签（按 `YearMonth` 统计已完成数与专注分钟）；全局搜索支持「包含已完成」开关，命中备注/第一步/负责人时在卡片下展示单行摘要。
  * **11. 快录 NLP 循环/`@event` 前缀与后台自动 WebDAV 备份**：4 语本地识别 `daily`/`每天`/`毎日`/`매일`/`every N days` 及 `@event`/`日程:`/`予定:`/`일정:` 直建日程；Android 新增 WorkManager 每日/每周后台自动 WebDAV 备份，双端展示最近备份时间戳。
  * **12. 清单多行批量录入**：任务清单 `···` 菜单新增「批量添加项目」（支持每行数量后缀自动解析）。
* [x] **v2.32.4 审阅加固与边界修复**：修复创建下一期后未同步地理围栏；强化设备日历跨账号移动（支持副日历 `OWNER_ACCOUNT` 归属识别、剥离跨账号不兼容 `EVENT_COLOR`、保留数值列类型、在后续实例清除重复时保留当前打开日程时间）；优化 ZERO 日程移至设备日历（将 `applyBatch` 移出 Room 写事务外、校验日历提醒上限、按目标日历区分幂等标记并刷新视图）；修复 Web 强制更新在 SW 未真正更新时误判成功的问题；扩展 `Q`/`Quarter`/`Term`/`Part` 分期前缀并修复 Web 弹窗全量已保存规则匹配及 Android `InstallmentDialog` 状态键；补齐 Android 无截止日时编辑/关闭待定分期提醒入口；修复快录快捷栏紧凑模式保留带文字按钮边距。
* [x] **v2.32.3 跨账号移动日程**。已有日程的移动入口默认收在备注下方。Android 可在设备上的可写 Google 账号之间移动个人日程，保留重复起点和多条提醒，带受邀者等服务商信息的日程交给原日历应用管理。网页版将单条导出收在编辑页下部。
* [x] **v2.32.2 修改日程所属日历**。Android 的已有 ZERO 日程可在编辑页移到设备上可写的 Google 等日历，连同重复规则及提醒一起移动。Web / iOS 可在编辑页导出单条日程，导入目标日历后自行删除原件。
* [x] **v2.32.1 分期任务继承设置**。新一期继承有效标签、提醒、优先级、预计用时、第一步和地点触发方式。截止日期可稍后填写，已有同一期保留单独调整。Room 11 和备份 v9 保存待定日期的提醒规则。
* [x] **v2.32.0 任务清单**。末尾用 `*2.5kg`、`＊３パック` 或 `×500g` 快速输入数量，点数量可修改。两端支持多行录入、调整顺序、隐藏已完成、复制未勾选项，以及把整份清单复用为同级新任务。
* [x] **v2.31.1 任务截止提醒**。可选提前 7 天或 14 天。仅日期任务使用全天提醒时间（默认 09:00），定时任务保留截止钟点。Android 选项在窄栏换行，网页显示预计通知时间，改期按当地日历移动长提前量。
* [x] **v2.31.0 本地新建下一期**。任务详情可按中英日韩或混写标题续号，预览、选择年度和期号并按系列记住每年期数。跨年保留数字格式，在原层级创建空日期任务或打开已存在的同一期。
* [x] **网页版强制更新（Android 基线 v2.30.3）**。设置首页可主动检查并应用线上网页版本。账号同步遇到无法读取的数据格式时也提供更新入口。更新保留登录和本机待同步任务，断网后可重试。
* [x] **v2.30.3 月历展开动效**。点选日期时，各周用约 300 毫秒为当天详情让出空间，收起时平滑复位。同周换日只淡换内容，跨周或中途连续点选会跟随最后一次选择。Android 遵循系统动画时长，网页遵循减少动态效果设置。
* [x] **v2.30.2 快录快捷栏**。Android 和 Web / iOS 按所在栏宽及中英日韩文字宽度分配按钮，宽栏铺满，窄栏先收间距，再将日历、连续输入和输入后的 AI 拆解显示为图标。触控目标至少 44dp，空间不足时分行。
* [x] **v2.30.1 旧账号升级同步修复**。Android 同步和「复制设备数据」兼容缺少日程集合的旧快照。Web / iOS 打开旧账号或读取旧访客工作区时补齐日程集合，保留任务、原同步基线和待上传的编辑。iPhone 网页快录点保存时保持输入焦点，防止按钮在手指抬起前移位。
* [x] **v2.30.0 开放画布改版 × 苹果式分周日历与独立日程 × Google Places 搜索（`main` 全端正式发布）**：
  * **日历全面升级**：新增「每周起始日」（周日 / 周一 / 周六）全局设置，作用于双端月/周/日视图、`ZeroMiniCalendar` 与桌面小组件；苹果日历式月视图纵向分周抽屉（格内日程条 + 内部滚动）；ZERO 独立跨端日程（Room 10 `calendar_events` 表、`MIGRATION_9_10`、`10.json`、备份 v8、`.ics` 与闹钟提醒，以及 Supabase 迁移 `20261204000100_calendar_events_sync.sql`）；Android 系统/Google 日历双向读写与「仅创建日程」权限恢复直达设置；修复强跳过下连续切月/切周卡死。
  * **Google Places API (New) 搜址与边输边联想**：新增 `GooglePlacesSearch.kt`（自动附带 Android 包名与 SHA-1 证书头，`places/{id}` 精简至 Essentials 免费档），预定日程（`CalendarEventEditorDialog`）与任务地点标签（`TagPlaceConfigDialog`）全面接入 Google Places 300ms 实时联想、文本搜索与地图反地理编码（大陆保留高德自动切换，未启用或离线时无缝降级本地/Nominatim；Web/iOS PWA 同步支持 Nominatim 实时建议）。
  * **Stitch `Base` 开放画布、`ZeroActionPill` 与循环任务完善**：Today 编辑感页眉与微尺、圆形快录与 inline `+` 托盘、`ZeroActionPill` 触控规范、循环按完成日间隔计算与「每月最后一天」、ATLAS 日夜状态持久化。
* [x] **v2.29.0 实时同步 × 反拖延闭环 × 上手引导（双端 + Supabase SQL）**：
  * **零成本实时云同步与字段级 LWW 自动合并**：新增 `supabase/migrations/20261202010000_realtime_signals_and_lww_merge.sql`（`public.zero_sync_signals` RLS + Realtime、`zero_private.bump` 触发信号、基于 `updatedAt` 的字段级 LWW `merge_record`）；Android（`SupabaseRealtimeClient.kt`，零第三方库）与 Web（`cloud-realtime.mjs`、`vercel.json` `wss:` CSP）实现仅前台建立 Realtime WebSocket 订阅（切换后台自动断开，降频轮询兜底），账号状态栏显示「实时在线」。
  * **反拖延 × 时间感现实校准闭环**：`WeeklyFocusCalibration` / `rollingEstimationBias` 计算近 30 天（`>= 2` 校准任务、`>= 15m` 实际用时、`|bias| >= 15%`）时间偏差倍率，在 Runway 容量栏实时显示修正后的现实总用时与超预算预警；当任务顺延 `deferCount >= 3` 时，在 Monolith / Runway 执行卡与 30 秒清仓卡显示温和微步提示并直达 AI 拆解或第一微步编辑。
  * **快速上手指南与设置入口一致性打磨**：双端新增无阻塞 3 步交互指南（`OnboardingGuideDialog.kt` / `onboardingDialog`，支持一键加载今日示例项目），空态与设置总览均提供入口；Android 外观页补齐执行主题（Monolith / Runway / ATLAS）切换器，交互总览对齐每日能量预算显示。
* [x] **v2.28.0 P2 Phase A 日历效率、快捷入口与同步安全（双端同步上线）**：
  * **日历时间块微调 + `.ics` 导出 + 系统日历写入**：Android 日历日视图支持时间块 `-30m`/`+30m` 快速位移，Web 日历日视图支持时间块拖拽换时段与 `-30m`/`+30m` 微调按钮；双端设置页新增 RFC 5545 标准 `.ics` 导出（`ZeroIcsExporter` / `exportIcs`），Android 任务详情 `···` 菜单新增「添加到系统日历」（`ACTION_INSERT`）。
  * **系统快捷方式与 Android 磁贴**：Android 新增控制中心快捷设置磁贴（`QuickCaptureTileService`）及桌面长按 3 项静态快捷方式（`shortcuts.xml`：快速录入、立即执行 NOW、30 秒清仓），适配全部 4 个动态图标入口；Web PWA 清单新增 `shortcuts` 与 `/?shortcut=capture|now|triage` 启动直达。
  * **云同步时效提示与冲突防误删保护**：双端账号卡片在同步完成后精确显示最近同步时间（`HH:mm`）；发生同步冲突点击「解决冲突」时，确认弹窗明确列出当前本地未删除任务/文件夹数量，并提供确认前「先导出本地备份」直达按钮。
* [x] **v2.27.0 P1 核心增强（双端同步上线）**：
  * **项目/任务树一键复制**：Android 与 Web 任务详情/行菜单支持「复制任务 / 复制整个项目」，深拷贝整棵未删除子树、标签与图片附件（重设完成态、计划、截止、提醒与拖延次数），并支持撤销回滚。
  * **专注时间感校准与项目耗时分布**：周回顾（`WeeklyReviewDialog` / `weeklyView`）新增「时间感校准」（汇总预计耗时 vs 实际专注用时偏差与偏离率）与「项目专注时间分布」（按顶层项目汇总本周专注分钟数）。
  * **多套命名智能筛选视图**：整理库筛选支持保存/切换/删除多组命名筛选视图（向下迁移旧版单个 `saved_vault_filter`），非空时固定显示在 VAULT 侧栏与筛选菜单。
  * **任务详情手动图片附件**：双端任务详情支持直接添加、更换与移除图片附件（统一压缩为 1600px / 1MB JPEG，沿用既有 Room `task_attachments` 与 JSON/WebDAV/云同步通道）。
* [x] **v2.26.0 P0 账户生命周期、离线模式、Web 持久化与专注常驻通知**：
  * Supabase（`20261202000100_p0_account_lifecycle_and_sync_cleanup.sql`）：新增 `zero_private.lookup_limits` 与限流版 `zero_find_recipient`（10 分钟 20 次上限 + PostgREST 400/429 防回滚计数）、`zero_update_nickname`、`zero_leave_task_access`（协作者主动退出非本人所有的共享分支）、`zero_delete_account`（含外键安全清理与 `overlay:` 行清理），并将三层 `zero_sync` 包装扁平化为单一 `public.zero_sync`；配套 `supabase/tests/zero_p0_lifecycle.sql` 事务回滚回归。
  * Web / iOS PWA：登录态 `zero-pilot-session` 改用 `localStorage` 持久化（兼容既有 `sessionStorage` 测试夹具），支持离线入口与退出登录状态区分，补充 `zero_rate_limit` 与 `PGRST202` 错误提示。
  * Android 专注通知与详情精简：`ZeroNotificationHelper` 强调色改为 SlateBlue（`0xFF476996`），新增静音低打扰 `CHANNEL_FOCUS_ONGOING` 进行中常驻计时通知；双端任务详情移除顶栏易歧义的文本「完了 / Done」按钮，统一收入 `···` 更多菜单首项；补全 16 个 4 语资源键及修改昵称 / 退出共享 / 账户注销 UI 与单测。
* [x] **v2.25.13 稳定性与账号/详情视觉统一**：修复重发验证码误用错误色、后台同步缺少昵称监听、存储会话解密失效兜底、`zero_profile_required` 映射、共享弹窗错误透传与非所有者权限边界，以及小组件撤销定时器异常保护；统一登录页主题与细线卡片、设置账号双卡片布局、分享管理行排与任务详情 58dp 顶栏高度，小组件任务行增加左侧 6dp 留白。
* [x] **v2.25.12 项目图标**：整理库列表和日历日程卡片用细分支线连接三个小圆点，原生与网页统一使用 13dp / 13px 的图标位。
* [x] **v2.25.11 卡片归属**：整理库列表和日历日程的子任务显示顶层项目，顶层任务和独立任务显示文件夹；两者使用不同图标。当前文件夹省略，跨文件夹同名项目在同一结果中才补文件夹。
* [x] **v2.25.10 整理库已完成任务显示**：Android 和 Web / iOS 整理库列表右上角「···」首项可切换「隐藏已完成任务」，默认开启，重启后保留。明确应用的状态筛选优先，清除或切换文件夹后恢复全局偏好。项目详情可临时展开已完成的后代，未完成的子任务在其父任务隐藏时仍可见。
* [x] **ZERO2DO 界面移植**：按 Compose 布局实现 MONOLITH 单任务、RUNWAY 刻度、ATLAS 地图舞台和 VAULT 三档分栏，移植清仓、专注和设置界面。构建直接读取安卓配色、字号、圆角、细边框及任务控件尺寸。浏览器回归覆盖三主题、八套配色和七种视口。
* [x] **ZERO2DO Web / iOS 首版**：基于 Android v2.23.1，NOW、VAULT、专注、计划、循环、清单、分层归类、月/周/日日历、优先级看板、清仓、回顾和回收站。四语文案与区域边界直接来自 Android。支持 IndexedDB、离线重启、JSON v1–v7 导入、v7 导出及恢复点、手动 WebDAV、兼容接口的 AI 和地点导航。
* [x] NOW ⇄ VAULT 双态架构 + 底部 48dp 切换器；直板/折叠屏双栏/平板三栏自适应 + 硬件快捷键
* [x] 无限级目录树、标签、日历、四象限矩阵、回收站、全局搜索与排序；30 秒清仓 Triage
* [x] 防误触机制：0.3s 长按完成、30% 阻尼滑动、3s 撤销胶囊、删除确认弹窗
* [x] 执行主题引擎：MONOLITH / RUNWAY / ATLAS（3D 地图，焦橙 `0xFFE54300` 无边界高斯渐变光晕、连续流体光带、正弦呼吸动效）
* [x] 地点标签（多地点、半径、名称可编辑）+ 后台地理围栏提醒；**v2.16.0**：标签默认时机 + 单任务覆盖（`TaskItem.placeTriggerOverride`：`null`=跟随标签 / `ENTER` / `EXIT` / `BOTH`），围栏按并集注册、触发时按任务过滤
* [x] AI 智能提取（相机/图片/语音/文本）与 AI 拆解；**v2.16.0**：添加前可编辑（预览卡内联改标题 + `AiDraftTextEditDialog` 编辑备注/标签/子任务；拆解项第一步/子任务/清单可内联编辑）；语音快速输入改为回填输入框并聚焦，不再直接提交
* [x] 4 语言（EN/ZH/JA/KO）完整本地化；WebDAV/JSON 备份；动态主题桌面图标与小组件
* [x] 发布流水线：GitHub Release + App Labs 门户（`shynw1983/app-hub` → https://app-hub-eight-flax.vercel.app）
* [x] **v2.16.1**：本地导入和 WebDAV 拉取在写入前校验备份结构，兼容 v1–v4；ATLAS 地点任务卡连续按住 300ms 完成一次，提前松手或取消会清零进度。
* [x] **v2.17.0 修复**：AI 提取和拆解按当前会话处理结果，忽略过期回复；移动标签后刷新围栏注册；本地 JSON 和 WebDAV 上传从同一个 Room 事务读取六张表的快照。
* [x] **v2.17.0 改进**：筛选结果长按打开项目或主任务；围栏半径最高 3 km；任务负荷增加 2 小时；同级标签手动排序并写入备份；已保存地点显示完整名称和地址；循环任务跳过本次可撤销；顶层任务在子任务后短右滑时自动对齐层级。
* [x] **v2.18.0**：VAULT 侧栏的文件夹和标签共用拖动手势。拖右侧抓手到行上下边缘可插入对应层级，拖到行中间移为子项，拖到同分区标题移到顶层首位。子树随行移动，折叠目标自动展开，长列表靠边自动滚动。
* [x] **v2.18.1**：文件夹与标签统一用抓手排序和换层级，移除长按菜单中的上移、下移和更换父级入口。抓起和切换有效落点时轻振，遵循全局振动开关。
* [x] **v2.19.0 ATLAS 启动镜头**：创建地图时直接指定初始镜头。有定位权限时最多等 2.5 秒，优先使用当前位置，之后才回退到首个地点任务或东京总览。迟到的定位直接居中，用户拖动地图或手动选点后保留其视角。
* [x] **v2.19.0 ATLAS 地图设置**：执行主题选择中可选 Google 地图或 Mapbox，Mapbox 提供标准与卫星样式。首次启用需在应用内填写 `pk.` 开头的公开令牌，地图选项保存在本机。两种地图共用任务、路线、定位和日夜切换入口。
* [x] **v2.19.1 ATLAS Mapbox 地名语言**：标准和卫星底图使用 ZERO 的有效语言配置，应用选择「跟随系统」时使用系统语言。中文按语言脚本或地区转为 Mapbox 支持的 `zh-Hans` / `zh-Hant`。
* [x] **v2.19.2 VAULT 侧栏返回**：窄屏和折叠双栏的侧栏处于打开过程中或已打开时，系统返回先关闭侧栏。再次返回时按原有顺序退出任务详情或离开应用。
* [x] **v2.19.3 ATLAS Google 夜间底图**：地面和加载背景使用哑光黑，建筑、水域与不同级别道路用中性灰区分，浅灰地名搭配焦橙任务光晕。
* [x] **v2.19.4 30 秒卡片整理**：卡片显示待归类或已逾期及截止日期。支持本轮跳过，任务归类保存成功后自动翻卡。仍待整理的任务下次打开时再显示。
* [x] **v2.20.0 数据可靠性**：备份恢复支持差异预览和本机恢复点，改期保留主动关闭提醒的设置，循环保存日期锚点，专注重开可恢复。
* [x] **v2.20.0 任务规划**：计划与截止日期独立，VAULT 可发起「今天做」和「立即做」，日历支持时间块，ATLAS 可切换今日行动和全部地点任务。
* [x] **v2.20.0 收集与整理**：支持普通系统分享、组合筛选、批量改期/移动/加标签、本周回顾、整理页完整文件夹和撤销放弃。优先级看板、状态栏和地图触控同步调整。
* [x] **v2.20.1 日期与执行**：快录及 30 秒整理可直接安排计划，改截止使用独立入口。「立即做」只临时切换 NOW，保留原计划。列表、侧栏、简报和小组件统一当天规则，定时任务超过截止时刻即算逾期。
* [x] **v2.20.1 高频操作**：批量操作后保留符合条件的勾选，列表可一键打开已保存筛选。日历日视图支持空白时段排任务和就地改计划。普通分享显示保存提示，快捷归类优先显示最近三个文件夹。
* [x] **v2.20.2 ATLAS 折叠屏排版**：快录、主题和设置固定在顶栏首行，任务范围、「どこでも」、整理和定位权限入口可换行。右侧地图工具条跟随顶栏高度。底部任务卡、快录和撤销条的实测高度决定 Google Maps 与 Mapbox 标识的留白。
* [x] **v2.20.3 ATLAS 卫星影像**：Mapbox 卫星选项直接使用 Satellite Streets 的栅格影像和地名。切换样式及更新留白保留镜头目标。首次影像请求失败时显示四语提示和重试，地图标注和路线继续使用既有任务数据。
* [x] **v2.20.3 ATLAS 中国大陆高德地图**：支持高德 SDK 的 ARM 设备在保存 Android SDK Key 和隐私同意后，根据镜头中心自动切换。边界在本机判断。离开中国大陆时回到偏好地图。高德绘制使用 GCJ-02，任务存储和地图间镜头使用 WGS84。
* [x] **v2.20.4 任务详情作业计划**：将作业计划移出截止日和通知卡，采用 ZERO 的细边框、等宽日期和可点击信息行。详情和日历共用的编辑弹窗沿用相同的样式，保留日期、时段与清除操作。
* [x] **v2.21.0 项目起始年月**：文件夹用于整理，项目由顶层任务与其子任务表达。顶层任务可从详情菜单设置起始年月，初次预选创建月。文件夹及全部列表的已设置顶层任务显示等宽年月，并可按年月排序。降为子任务时隐藏年月，升回顶层后恢复显示。Room 8 和备份 v7 持久化该字段。
* [x] **v2.21.1 任务清单与备注链接**：任务详情在层级子任务下显示清单，可新增、勾选、编辑和移除，显示完成数。旧备注中的 Markdown 勾选项和 AI 拆解生成的勾选项沿用原数据。备注预览可打开纯网址和 Markdown 链接，编辑框上方显示可点击的网址入口。

* [x] **v2.22.0 全局地图与导航**：设置和 ATLAS 共用三个供应商的选项与配置。中国大陆自动切高德默认开启，考虑当前位置与地图中心。围栏可直接地图选点，高德模式下用高德查询地点和地址，保存 WGS84。导航按当前位置与目的地决定是否打开高德，未安装客户端时打开高德网页目的地。

* [x] **v2.22.1 地图设置层级**：Google、Mapbox 和高德固定在同一组。选择供应商只更改默认项。Mapbox 和高德使用相同的独立配置入口，并将区域自动切换放在单独的一行。

* [x] **v2.23.0 前端与交互**：整理库按每栏宽度排工具栏，筛选留在主列表，详情优先展示已有内容，周回顾按顶层项目任务汇总。快录收拢工具；日历支持分钟排程；窄栏看板按优先级分组。执行主题遵循配色，卡片整理突出跳过。
* [x] **v2.23.0 操作与设置**：永久删除前确认实际整棵任务树，切换专注时保护进度；支持读屏或键盘完成任务及移动目录、桌面 10 秒撤销。ATLAS 显示导航目的应用，地图选点预览半径；全局设置分组，AI 和 WebDAV 凭据可先测试再保存。

* [x] **v2.23.1 ATLAS 任务选择器**：单任务和多任务使用同一行高，与长按完成对齐。多任务在行内提供上一项、页码和下一项。

* [x] **v2.23.2 任务详情**：第一步、子任务、清单、备注和任务设置直接显示。新建和已有任务均可滚动填写，Android 与 Web / iOS PWA 同步。

* [x] **v2.23.3 任务详情顺序**：标题同行可改优先级，下方是计划、截止和预计耗时。正文依次显示备注与附件、第一步、清单和子任务。编辑截止时可直接设置提醒。
* [x] **v2.23.4 任务详情对齐**：计划、截止和预计耗时平分整行，窄栏大字号改为纵排。备注、第一步、清单和子任务共用左右边线、分区标题和输入框尺寸，清单的加号和回车均可连续录入。
* [x] **v2.23.5 跨页对齐**：整理库双栏共享顶栏高度，列表、日历、快录和矩阵使用 16dp 边距。日历按当前栏宽和字号分行，日期和日程可一起滚动。执行、清仓、专注及设置沿用原主题的细线、等宽数字和对齐方式。

* [x] **v2.24.1 内测版桌面组件**：标准、紧凑及专注列表可滚动，周日程可点日期查看任务。自适应组件拉大后切换月历。完成与撤销绑定当前账号或访客工作区。
* [x] **Web 登录入口（2026-11-30）**：访客从 NOW、VAULT 或同域 `/login/` 直接打开邮箱表单。桌面 Chrome 和手机尺寸 WebKit 已验证入口与离线打开；从旧缓存升级后仍能读到原访客任务。

* [x] **v2.24.2 任务分享**：安卓和 Web 从任务详情「⋯ → 分享任务」邀请指定邮箱，邀请绑定当前顶层任务。子任务显示共享范围说明；设置保留登录、同步、访客数据复制和加入邀请。

* [x] **v2.24.3 子任务协作**：可以从任意层级分享该任务及其现有和未来子任务。受邀人在自己可见的层级里编辑，同步保留所有者的原始父级。多个邀请重叠时同一任务只出现一次。

* [x] **v2.25.3 折叠屏快速输入**：标题、语音和保存使用独立的输入行。今天、明天和日历在下方按栏宽换行，当前计划日期直接显示在对应按钮上。Android 和 Web 共用已有四语文案。
* [x] **v2.25.9 整理库筛选**：当前文件夹、收集箱和全部列表先纳入项目各级子任务，再筛选状态、日期及标签。筛选标题显示匹配总数，全部状态和已完成默认展开完成项。Web / iOS 同步修正树形范围和计数。
* [x] **v2.25.8 项目文件夹归属**：拖入或指定新父任务时整棵子树跟随新文件夹；同级排序、升到顶层保留现有归属。安卓撤销恢复各项原文件夹。旧工作区首次打开时补齐空缺，保留已有的非空分类。Web / iOS 的「全部」同步显示文件夹路径。
* [x] **v2.25.7 安卓桌面组件**：任务组件采用固定原生 RemoteViews；日期、分页、切换列表/日历、展开第一步和备注、完成/撤销直接发送广播。桌面不启动中转 Activity，十秒撤销清理使用进程内计时和系统非唤醒闹钟。窄屏「⋯」可切视图。
* [x] **v2.25.6 桌面组件交互**：列表、周、月和日复用操作栏和集合；导航顺序写入每个组件的持久状态。配置按实例更新，本地任务快照在事务提交后替换，撤销到期只处理匹配回执。
* [x] **v2.25.5 桌面周视图**：周一至周日横排，每天下方显示任务标题，拉高可显示更多任务；超出空间时显示余数，点日期查看当天全部。原有周组件和自适应日历的周布局同步更新。
* [x] **v2.25.4 共享标志**：已接受的直接和继承权限为任务标题增加双人图标。待接受邀请保留在共享名单，最后一份有效授权移除后图标随同步消失。
* [x] **v2.25.2 分享名单**：从任务详情「分享任务」即可按昵称看到已有成员、待接受邀请和继承来源；查找直接共享的对象时显示现有状态，发送邀请后自动更新名单。
* [x] **v2.25.1 管理共享**：任务详情新增成员和邀请列表。按昵称查看直接与继承权限，在来源任务确认后撤回邀请或移除成员，其他授权各自有效。
* [x] **v2.25.0 公开注册与站内邀请**：打开 Android、Web 或 iOS PWA 即可用邮箱验证码登录或注册。新用户选择唯一昵称，旧账号补填一次。任务详情支持以昵称或邮箱查找用户，显示名字后发送邀请；受邀人查看邀请人昵称并在 ZERO 内接受。

## 4. 当前进度与待解决问题

**2026-12-08 · v2.33.5**。完成双端（Android + Web / iOS PWA）全局结构移动与批量操作同步安全撤销（侧边栏文件夹/标签排序嵌套、单任务/Triage 移动、批量移动/改期/打标签、10 步 LIFO 撤销栈、4.5s `UndoCapsule`、冲突守卫及桌面/平板 `Ctrl/Cmd+Z` 快捷键）。Android 297 项单测通过、1 项本地 Supabase 联测跳过（含 `MainViewModelStateTest` 多步栈与并发冲突用例）；Web 65 项单测通过（含 `web/tests/undo-history.test.mjs`）。

**2026-12-07 · v2.33.4**。完成双端触控震动反馈四档强度调节（关闭 / 轻柔 / 标准 / 强劲，默认标准档并校准线性马达脉冲时长与振幅，设置页支持即时试震预览）。Android 295 项单测通过、1 项本地 Supabase 联测跳过（含新增 `ZeroHapticsTest`）；Web 62 项单测通过。

**2026-12-07 · v2.33.3**。生产推送迁移已核对服务角色、普通客户端权限及夏令时实例。GitHub 自动调度曾相隔近 6 小时，现由现有 Vercel Pro 项目每 5 分钟调度，GitHub 保留作后备。生产请求日志已确认 09:40 JST 自动调用返回 HTTP 200。Android 291 项通过，另有 1 项需要本地验证码服务的联测跳过。Web 61 项单测和 9 份隔离 SQL 回归通过。Chromium 桌面与手机、iPhone 尺寸 WebKit 及两种引擎的主题回归通过。主题测试使用本地同步响应，避免 WebKit 将阻断的外部请求计为页面错误。通用与 ARM64 安装包已核对签名、架构、16 KB 对齐与 SHA-256。

**2026-12-07 · v2.33.2**。Android 10、14 在 1 MiB CursorWindow 下验证旧附件内容、任务复制、备份还原和同步数据，覆盖 3 MiB 上限。Android 289 项全部通过，包含本地 Supabase 验证码与共享账号联测。Web 57 项通过，Chromium 桌面、手机和 WebKit 手机流程及两种引擎的主题检查通过。通用和 ARM64 APK 已核对版本、签名、ABI、对齐、SHA-256 和附件分段查询。

**2026-12-07 · 实时同步**。线上迁移 `supabase/migrations/20261206223027_realtime_scope_membership.sql` 仅检查调用者本人是否属于信号对应的项目。普通账号无需读取私有成员表。8 份 SQL 在隔离的官方 Supabase PostgreSQL 上全部通过，覆盖个人、共享、无关及已撤销成员。Mac Chromium 与 PLP110 真机 Android WebView 使用独立的本地验证码会话。关闭轮询并等 Realtime 确认订阅后，Mac 到手机及反向的个人任务刷新分别为 2.31 秒、10.14 秒，跨账号共享任务改名分别为 2.49 秒、10.72 秒。两端均记录到 WebSocket 信号、同步响应和任务列表更新。生产已核对迁移与权限，设备联测使用隔离账号。

**2026-12-07 · v2.33.1**。第一批六项已修复。生产库已应用并核对 `supabase/migrations/20261206203254_workspace_backup_and_delivery_guards.sql`，旧网页订阅会暂停投递。升级后需为当前 Android 工作区重新配置旧 WebDAV，并在对应网页账号重新启用旧推送订阅。Room 12 与备份 v10 兼容。Android 285 项通过、1 项本地 Supabase 联测跳过；Web 56 项通过，Chromium 与 WebKit 流程及主题均通过。隔离 PostgreSQL 验证有效订阅 200、重置后旧链接 404、新链接 200。两份 APK 已核对版本、ABI、签名与 SHA-256。历史 SQL 回归已在后续实时权限修复中全部通过。当时记录的 Android 附件问题已在 v2.33.2 修复。

**2026-12-07 交接**。本轮 **ZERO `v2.33.0`**（`versionCode = 107`，Room **12**，备份 **v10**）1–12 全部能力、GitHub CI 修复（[`47620919902`](https://github.com/shynw1983/zero/actions/runs/47620919902) / [`47634353479`](https://github.com/shynw1983/zero/actions/runs/47634353479) 全绿）、Supabase 远程迁移（`20261206000100_v233_all_features.sql`）、Vercel 全量 6 项环境变量与 5 分钟 `push-dispatch.yml` 定时任务（[`47634411703`](https://github.com/shynw1983/zero/actions/runs/47634411703)）均已在线生效并验收通过，工作区无未提交源码改动。另已沉淀 **4 套「新功能介绍卡片浮窗」交互原型**（`zero-feature-cards-preview.html`，位于会话 `98b7490e-5503-4e4e-9b9d-0054d40409a2` artifact 目录，尚未改生产代码，待用户后续唤起选定方案后再实装）。

**2026-12-06（v2.33.0 全量发布：功能 1–12 全部落地）**。已完成 1–12 全部分步实现与测试（代码提交 `1cc8205`，CI 浏览器/WebKit 修复 `ba773b9`，App Labs 提交 `ba77cf4`）：`testDebugUnitTest` **284 项通过、0 失败、1 项本地 Supabase 集成测试跳过**；Web `node --test web/tests/*.test.mjs` **53 项全通过**，`python3 web/build.py` 资源哈希为 `8a58489a70b48872`（44 离线资源，线上 `https://zero2do.vercel.app/web-release.json` 及 `/api/calendar-feed?token=invalid` HTTP 404 已核对上线）；GitHub Actions 全量 CI 浏览器回归（Chromium 桌面/手机 + WebKit 手机 + Chromium/WebKit 三主题八配色七宽屏样式对照）全绿；通用 APK（`165,571,953` 字节，SHA-256 `6802d489094beebc39b992ccb647d0a174b3eab89240c52dc6f15d1a8b51d87b`）与 ARM64 APK（`73,777,122` 字节，SHA-256 `228706c372ca7e8f7857ce2e55c7ef01ff6cfb1d9b72ac4a58b7df39d242ee1a`）均已核对签名（`CN=Android Debug` SHA-1 `9d08b4d7cc77d342b6f7652df09aac076f85feea`）、`versionCode=107` 及 HTTP 200 下载。[Android 发布记录](https://github.com/shynw1983/zero/releases/tag/v2.33.0) · [Web CI 全绿记录](https://github.com/shynw1983/zero/actions/runs/47620919902)
* **云端配置已全面就绪并验收通过（2026-12-06）**：
  1. 已在 Supabase 项目 `uoojxnecjayvyzukqsbv`（`zero`）成功执行 `supabase/migrations/20261206000100_v233_all_features.sql`（含 `zero_update_member_role` 参数名兼容修复与 `write_comment` 查看者评论权限放行）。
  2. 已在 Vercel 项目 `zero2do` 配置全量 6 个环境变量（`SUPABASE_URL`、`SUPABASE_SERVICE_ROLE_KEY`、`VAPID_PUBLIC_KEY`、`VAPID_PRIVATE_KEY`、`VAPID_SUBJECT`、`CRON_SECRET`）。
  3. 已配置 GitHub Actions 定时推送工作流 [.github/workflows/push-dispatch.yml](.github/workflows/push-dispatch.yml)（每 5 分钟携带 GitHub Secret `CRON_SECRET` 调用 `https://zero2do.vercel.app/api/push-dispatch`）。

**2026-12-06（v2.32.4 审阅修复与发布）**。基于 v2.30.1–v2.32.3 代码审阅完成全部 7 项修复并发布至全端（提交 `cb4edcc`）。Android `testDebugUnitTest` **279 项通过、1 项本地 Supabase 集成测试跳过**；Web `node --test web/tests/*.test.mjs` **48 项全通过**，`python3 web/build.py` 构建资源哈希为 `4f466bc143f80246`（线上 https://zero2do.vercel.app/web-release.json 已核对一致）。通用 APK（`165,471,409` 字节，SHA-256 `5ed3a2c3c3e9bc424950908856a317980392239ee67a3d37db51c42cad918754`）与 ARM64 APK（`73,676,578` 字节，SHA-256 `6236769ddd305316dd782967f2cb31ba5377c5c7e8395ef34bb275fdfb61a213`）均已核对签名（`CN=Android Debug` SHA-1 `9d08b4d7cc77d342b6f7652df09aac076f85feea`）与 HTTP 200 下载，App Labs 发布提交为 `5b63b2d`。[Android 发布记录](https://github.com/shynw1983/zero/releases/tag/v2.32.4)

**2026-12-06 交接**。本轮分期续号与设置继承、提前 7 天和 14 天提醒、清单数量与复用、日历迁移均已发布。最新功能提交为 `81cae76`，本轮功能代码已全部提交。v2.32.3 的通用与 ARM64 安装包均已核对签名和下载校验值，App Labs 发布提交为 `7aec06d`。正式网页版资源版本为 `9fce73dcc7ed16f3`，桌面 Chromium 与 iPhone 尺寸 WebKit 均已验证备注下方的单条导出入口。[Android 发布记录](https://github.com/shynw1983/zero/releases/tag/v2.32.3) · [发布提交的 CI 结果](https://github.com/shynw1983/zero/actions/runs/47456479574)

**2026-12-05（v2.32.3，Google 日历跨账号）**。以两个同名日历验证双向移动、多条提醒、从系列中段打开、跨夏令时修改、写入失败回滚，以及邀请和例外日期保留原件。Android 274 项通过，1 项本地集成测试跳过。Web 44 项通过，Chromium 和 WebKit 已验证折叠入口与单条导出。真实 Google 账号的云端同步待双设备复查。

**2026-12-05（v2.32.2，日程所属日历）**。Android 已验证目标不可写时保留原件，以及在目标提交后中断时重试可复用同一日程。桌面 Chromium 和 iPhone 尺寸 WebKit 已实测单条 .ics 导出，包含原有提醒、重复规则和地点。真实 Google 账号的跨设备同步待实机复核。

**2026-12-05（v2.32.1，分期提醒与标签）**。Android 270 项通过，1 项本地 Supabase 集成测试跳过，已核对旧数据库迁移与备份恢复。Web 44 项测试通过。桌面 Chromium 与 iPhone 尺寸 WebKit 已验证断网续号、重新打开、标签、优先级及填入 6 月 30 日后得到 6 月 16 日 08:30 的通知。自定义钟点和夏令时使用纽约时区用例验证。实体手机后台通知送达待复核。

**2026-12-05（v2.32.0，发注与日常清单）**。桌面 Chromium 和 iPhone 尺寸 WebKit 已验证日语多行录入、数量增改清除、勾选、隐藏、排序、复制文本、复用及刷新后读回原单。Android 267 项通过，1 项本地 Supabase 集成测试跳过。Web 42 项规则测试通过。系统剪贴板向第三方应用的交互仍待实机复核。

**2026-12-05（v2.31.1，任务提前通知）**。Android 264 项通过，1 项本地 Supabase 集成测试跳过。Compose 已在日语 250dp、150% 字号下验证「7日前」「14日前」换行与可点击范围。Web 40 项规则测试在东京与纽约时区均通过，桌面 Chromium 与 iPhone 尺寸 WebKit 已验证具体提醒时间、改截止日期、定时任务、关闭提醒和自定义全天钟点。

**2026-12-05（v2.31.0，分期任务续号）**。Android 262 项通过，1 项需本地 Supabase 的集成测试跳过。Web 39 项规则测试通过。桌面 Chromium 和 iPhone 尺寸 WebKit 验证断网创建「令和9年度第1期」、去年同期截止日提示、重开去重、自定义数字和歧义确认。原生 Compose 验证日文入口与账号、项目间规则隔离。

**2026-12-04（v2.30.3，月历日期展开）**。Android 逐帧回归验证展开、收起、同周换日、快速跨周点选及月末点入下个月。Android 258 项通过，1 项本地 Supabase 集成测试跳过。Web 规则测试 36 项通过。Chromium、WebKit 已验证正常动效与减少动态效果设置，手机布局已用同日 12 项任务核对日期对齐和详情滚动。

**2026-12-04（v2.30.2，四语快录快捷栏）**。原生 Compose 与 Chromium、WebKit 均已验证 320 / 340 默认字号单行、500 宽栏铺满和 280 搭配 160% 字号分行。浏览器已核对优先级、计划和文件夹写入。Android 全量 258 项通过、1 项本地 Supabase 集成测试跳过，Web 规则测试 36 项通过。

**2026-12-04（v2.30.1，旧工作区升级同步）**。已用 v7 快照在旧 Android 客户端复现 `No value for calendarEvents`。v2.30.1 升级回归覆盖任务离线修改、日程首次上传及旧访客快照。Chrome 和 iPhone 尺寸 WebKit 已验证写回后的下一次同步无重复变更。线上同步接口在截图时段有成功响应，已确认正式库接受日程记录。

**2026-12-04（v2.30.0 正式发布并合并至 main —— 交接 Codex）。** `feat/ui-redesign-base`（Preview 1–14）已快进合并回 `main` 并发布 **ZERO `v2.30.0`**（`versionCode = 96`，Room **10**，备份 **v8**，提交 `d5c6666`）：
* **发布物**：[GitHub Release v2.30.0](https://github.com/shynw1983/zero/releases/tag/v2.30.0)（通用包 `165,409,837` 字节，SHA-256 `c906d6cb8f9d4200e37a506be8655f025125ac9b4f41699401bbfcf5865a667a`；ARM64 包 `73,615,006` 字节，SHA-256 `bf1cc0184ae7294095bf7cf893ef776fd10025c859b32e96f1fe8afa2aa17701`；双包签名均为 `CN=Android Debug` SHA-1 `9d08b4d7cc77d342b6f7652df09aac076f85feea`）、App Labs（`d068898`）及 Web 正式版（`https://zero2do.vercel.app`，`zero2do-b185d482f80cc77b`）。
* **核心状态**：工作区无未提交源码改动；Supabase 迁移 `20261204000100_calendar_events_sync.sql` 已由用户在线执行；用户正在 Google Cloud 控制台为 `MAPS_API_KEY` 启用 **Places API (New)**（`places.googleapis.com`，App 端 `places/{id}` 已按 Essentials 免费档优化）；本地 `node --test web/tests/*.test.mjs`（36/36）、`testDebugUnitTest` 与 `lintVitalRelease` 均已全绿（`/private/tmp/zero-beta-tools` 因 macOS `/tmp` 自动清理暂缺 Playwright，如需跑浏览器视觉对照需先重装）。

**2026-12-04（`feat/ui-redesign-base` Preview 12：日历周起始日与日程管理）交接。** 已在 `feat/ui-redesign-base`（提交 `86ac110`）发布至 [v2.29.0-ui-preview.12](https://github.com/shynw1983/zero/releases/tag/v2.29.0-ui-preview.12)（arm64 APK 73,579,986 字节，SHA-256 `a2a86d0aebae34504f7c7c836def88dd33372dbc6d760688336b70c48b71acd7`），`main` 与正式版 `v2.29.0` 保持未动。包含每周起始日设置（周日/周一/周六，双端 + 桌面组件联动）、ZERO 内置独立日程（Room v10 `MIGRATION_9_10` / 备份 v8 / `.ics` / 提醒）及 Android 系统日历 `CalendarContract` 双向读写，支持地点选点与导航；云同步迁移 `supabase/migrations/20261204000100_calendar_events_sync.sql` 已由用户在 Supabase 执行。验证基线：Web `python3 web/build.py` + `node --test web/tests/*.test.mjs` **36/36** 通过；Android `testDebugUnitTest` + `lintVitalRelease` + `-PzeroArm64Only=true assembleRelease` 全通过（`/private/tmp/zero-beta-tools` 因 macOS `/tmp` 清理暂缺 Playwright 包，本轮未跑 Playwright 浏览器脚本）。

**2026-12-03（`feat/ui-redesign-base` Preview 1–11）交接。** 已在隔离分支 `feat/ui-redesign-base` 完成 11 轮 UI/UX 与循环/ATLAS 细节打磨并发布至 [v2.29.0-ui-preview.11](https://github.com/shynw1983/zero/releases/tag/v2.29.0-ui-preview.11)（提交 `92585bb`，arm64 APK SHA-256 `28df54a38f10d6c903d5ec1dfe69acaa5ba2d9124a581d9c13151258bdc5d0c9`）；`main`（`a36bd0a`）与正式版 `v2.29.0` 保持未动以便无损回滚。零 Room 数据库（仍为 v9）/ 备份（v7）/ 云端 SQL 变更。验证基线：Web `python3 web/build.py` + `node --test web/tests/*.test.mjs` **35/35** + Chromium & WebKit `theme-parity.cjs` 全通过；Android `testDebugUnitTest` + `lintVitalRelease` + `-PzeroArm64Only=true assembleRelease` 全通过。

**2026-12-02（v2.27.0）交接。** v2.27.0 完成全部 **P1** 路线图功能并同步至 Android 与 Web / iOS PWA（任务树复制、周回顾时间感校准与项目专注分布、多命名智能筛选视图、详情页手动图片附件管理，无需数据库版本升级）。**P0 + P1** 均已闭环；下一步可推进 **P2**（轻协作负责人/实时推送、日历时间块双向同步/拖拽、快捷指令/Tile）与日语折叠屏实机验收。

**2026-12-02 交接。** v2.26.0 完成 P0 路线图全部修复（Supabase 账号生命周期/限流/同步扁平化迁移已由用户在云端执行，Web `localStorage` 持久登录与离线模式，Android 进行中专注常驻通知，详情页移除顶栏文本完成按钮，修改昵称/协作者退出共享/永久注销账号）。后续继续按既定路线图推进 P1 与 P2（并在日语折叠屏真机验收第 6 节项目）。

**2026-12-01 交接。** v2.25.13 的代码和发布记录已推送到 `main`。已完成代码缺陷排查与账号/详情/小组件界面统一。下轮优先在用户的日语折叠屏复核项目图标、账号设置与详情顶栏，以及厂商桌面刷新，再按第 6 节继续。

**2026-11-29 交接。** 前端审查的 17 项改动已随 v2.23.0 发布，v2.23.1 统一了 ATLAS 任务选择器高度，v2.23.2 恢复了任务详情的直接编辑，v2.23.3 将优先级和时间安排移到顶部，v2.23.4 统一了详情的对齐、间距和录入行。待折叠屏真机验收。本机保留[原始设计审查](outputs/design-review-v2.22.1/ZERO-前端设计审查.html)和[五组新旧界面对照](outputs/design-review-v2.23.0/ZERO-界面对照.html)。

* **当前进度**：v2.25.13 / code 91（`207bea2`）已发布至 GitHub、App Labs（`00dd097`）及网页版。ARM64 包 73,403,016 字节（SHA-256 `43040a09fe64035595efe7128082f546cf93d9b29a61149a1a1adad34282c676`），通用包 165,197,847 字节（SHA-256 `b655c9610383c10f6275b2158bed745f1b27903ac61e9214097b9c31822dabc2`），两包签名、架构、16 KB 对齐、SHA-256 和公网下载（HTTP 200）已核对。网页生产资源（`zero2do-7b2f1828467675c1`）与本地构建一致，线上浏览器回归与 CI 通过。[下载](https://github.com/shynw1983/zero/releases/tag/v2.25.13) · [发布回归](https://github.com/shynw1983/zero/actions/runs/46656262599)。
* **上版项目图标（v2.25.12）**：v2.25.12 / code 90（`30940a2`）已发布至 GitHub、App Labs（`86ba74a`）及网页版。[下载](https://github.com/shynw1983/zero/releases/tag/v2.25.12) · [发布回归](https://github.com/shynw1983/zero/actions/runs/46543770462)。
* **上版已完成可见性**：v2.25.10 / code 88（`62ceac6`）已发布至 GitHub、App Labs（`fad583b`）及网页版。ARM64 和通用 APK 已核对签名、包名、架构、16 KB 对齐、SHA-256 和公网下载。网页首页、登录页、离线资源与本版构建一致，线上浏览器交互及 CI 均已通过。[下载](https://github.com/shynw1983/zero/releases/tag/v2.25.10) · [发布回归](https://github.com/shynw1983/zero/actions/runs/46497194835)。
* **上版筛选修复**：v2.25.9 / code 87 已正式发布（`b1099e8`）。Android Compose 已验证同一文件夹在全部、未完成、已完成之间切换后的行和标题数量。Web 正式站经桌面 Chromium 和手机尺寸 WebKit 验证，GitHub 两包签名、摘要和公网下载以及 App Labs `cee061a` 已核对。[下载](https://github.com/shynw1983/zero/releases/tag/v2.25.9) · [发布回归](https://github.com/shynw1983/zero/actions/runs/46483406293)。
* **上版文件夹修复**：v2.25.8 / code 86 已发布（`6b2824d`）。GitHub 两包签名与上版一致，大小、SHA-256 和公网下载已验证。App Labs `25341df` 已上线。正式站 Chromium 桌面和手机尺寸 WebKit 均验证了拖入已有项目、子树文件夹标签和撤销。[下载](https://github.com/shynw1983/zero/releases/tag/v2.25.8) · [发布回归](https://github.com/shynw1983/zero/actions/runs/46465764651)。
* **上版桌面验证**：Android 11 Launcher3 的同一组件、同一批离线任务已复现 v2.25.6 日期点击启动透明 Activity 并暂停桌面。新版本验证了连续翻日、切换列表/日历、展开、完成/撤销、进程被回收后的首击和撤销自然到期。系统日志未出现桌面暂停、ZERO 包变化或组件加载错误。[桌面录屏](outputs/widget-v2.25.7/launcher.mp4) · [旧版对照](outputs/widget-v2.25.7/launcher-v2.25.6.mp4)。
* **Web 首发记录**：`ae896b5` 已部署到 https://zero2do.vercel.app ，正式首页与本地构建一致，Vercel 已绑定 `shynw1983/zero:main`。19 项 Web 规则回归、195 项 Android 测试通过；GitHub CI 与生产浏览器验收覆盖 Chromium 桌面/手机和 WebKit 手机视口的新增、存储、计划、专注、长按、撤销与断网重载。新版本就绪后顶栏可应用更新。
* **Web 安卓界面移植**：`8104444` 已发布到同一域名。21 项规则回归通过，正式站点经 Chromium 与 WebKit 验证三种主题、八套配色、七种宽度及录入、计划、专注、撤销、离线恢复。本地对照报告位于 `outputs/web-android-ui/index.html`。主题回归等待选择器关闭后读取舞台，并检查在配色保存期间连按返回能退出设置。偏好写入按序执行，后台完成的保存尊重当前页面。
* **桌面组件发布记录**：`v2.25.7` 对应 `99a2229`。ARM64 包 73,399,467 字节，通用包 165,194,298 字节。两包签名、架构、16 KB 对齐、SHA-256、公网下载及 App Labs `f9326a6` 已核对。正式站经桌面和手机 Chromium、手机尺寸 WebKit 验证。[GitHub Release](https://github.com/shynw1983/zero/releases/tag/v2.25.7) · [App Labs](https://app-hub-eight-flax.vercel.app) · [发布 CI](https://github.com/shynw1983/zero/actions/runs/46437504708)
* **五人内测基线（v2.24.0 / code 74）**：设置内的邮箱验证码、个人跨端同步、指定邮箱项目邀请、共享任务编辑和冲突恢复。本地 Supabase Auth、Mailpit 和 PostgreSQL 已验证邮箱验证码登录、同账号个人同步、邀请和成员回写，以及重试和个人计划隔离。Android 204 项及 Web 24 项测试通过，通用 Release APK 构建通过，签名与 v2.23.5 一致；已从同一账号的 iPhone 尺寸 WebKit 读到 Android Room 写入的私人任务和共享修改。Chrome、WebKit 均通过布局及离线回归。Android 切换账号会清空上个工作区的撤销、搜索、任务选择和未确认的恢复预览。内测分支为 `codex/supabase-five-user-pilot`。
* **托管验证码（2026-11-30）**：东京 `zero` 使用 Resend 通过 TLS SMTP 发信，发件人为 `ZERO <no-reply@foundr1.jp>`。专用密钥仅能从已验证的 `foundr1.jp` 发信。正式环境按仓库模板显示六位验证码，十分钟有效。两个内测地址各请求一次，Auth 均返回 HTTP 200，Resend 均记录为 `delivered`。
* **当前涉及的核心文件**：
  * 第三批涉及 `vercel.json` 的生产定时任务、`supabase/migrations/20261207002717_push_reminder_delivery.sql`、`api/{push-dispatch,_lib/ics-feed}.mjs`、`web/src/{push,cloud-sync,templates,app,views}.mjs`、`core/common/{TaskTemplateBuilder,SyncedPreferencesCodec}.kt`、`data/repository/{TaskRepositoryImpl,TagRepositoryImpl}.kt`。回归见 `supabase/tests/zero_push_reminder_delivery.sql`、`V233FeaturesTest.kt`、`web/tests/{v233-features.test.mjs,browser-smoke.cjs}`。
  * 日历移动与导出的回归用例见 `app/src/test/java/com/zero/todo/data/calendar/DeviceCalendarMoveTest.kt`（账号间移动、提醒及回滚）、同目录的 `GoogleCalendarSourceTest.kt`（ZERO 日程移到设备日历），以及 `web/tests/event-calendar-flow.cjs`（折叠入口、导出内容和原件保留）。
  * 提醒计算、改期和选项见 `core/common/TaskReminderTiming.kt`、`feature/{taskdetail/TaskDetailPane,main/MainViewModel}.kt`、`data/repository/TaskRepositoryImpl.kt` 和 `web/src/{model,views,app,settings-view}.mjs`。回归见 `TaskReminderTimingTest.kt`、`TaskPlanRowTest.kt` 和 `web/tests/{model.test.mjs,browser-smoke.cjs}`。
  * 分期续号见 `core/common/InstallmentTitle.kt`、`feature/taskdetail/InstallmentDialog.kt`、`data/repository/TaskRepositoryImpl.kt` 及 `web/src/{installments,installment-dialog,app}.mjs`。两端读取同一套四语样例 `app/src/test/resources/installment-titles.tsv`。
  * 网页强制更新见 `web/src/{web-update,settings-view,cloud-account,app}.mjs`、`web/build.py` 和 `vercel.json`。双版本浏览器回归见 `web/tests/browser-smoke.cjs`：先等待首个离线包激活，再验证断网重试、升级及待同步任务保留。正式站日文 Chrome 已通过「強制更新」确认版本。
  * 月历日期展开和收起见 `feature/calendar/CalendarPane.kt`、`web/src/{views,app}.mjs` 与 `web/src/app.css`。中间帧与连续换日回归见 `feature/calendar/CalendarNavigationTest.kt`、`web/tests/theme-parity.cjs`。
  * 升级同步兼容见 `data/cloud/CloudDocuments.kt`、`web/src/store.mjs`，网页快录保存的焦点保护见 `web/src/app.mjs`。旧快照、离线编辑和新增日程回归见 `data/cloud/CloudAccountTest.kt` 和 `web/tests/browser-smoke.cjs`。
  * Google Places API (New) 搜址/联想与日历连续切月修复：`core/geofence/{GooglePlacesSearch,PlaceSearchEngine}.kt`、`feature/calendar/{CalendarEventEditorDialog,CalendarPane,GoogleCalendarIntegration}.kt`、`feature/folder/TagPlaceConfigDialog.kt`、`web/src/{integrations,dialogs,app}.mjs`、`web/src/app.css`、`web/platform.md`；回归见 `core/geofence/PlaceGeofenceTest.kt`、`feature/calendar/CalendarNavigationTest.kt`。
  * 日历周起始日与日程管理：`domain/model/{CalendarWeekStart,CalendarEvent}.kt`、`core/common/{CalendarEventSchedule,RecurrenceRule,ZeroIcsExporter}.kt`、`data/local/{ZeroDatabase,DatabaseModule,entity/CalendarEventEntity,dao/CalendarEventDao}.kt`、`data/repository/{CalendarEventRepository,CalendarEventRepositoryImpl,EntityMappers}.kt`、`data/preferences/UserPreferencesRepository.kt`、`data/backup/ZeroBackupManager.kt`、`data/cloud/CloudDocuments.kt`、`data/calendar/GoogleCalendarSource.kt`、`core/notification/{ReminderScheduler,ZeroNotificationHelper,ZeroReminderReceiver}.kt`、`feature/calendar/{CalendarPane,CalendarEventEditorDialog,GoogleCalendarIntegration,ZeroMiniCalendar}.kt`、`feature/settings/SettingsOverlay.kt`、`feature/tasklist/UndoCapsule.kt`、`feature/main/{MainViewModel,ZeroAppRoot,ZeroAdaptiveShell}.kt`、`widget/{WidgetCalendar,TaskWidgetFrame,TaskWidgetPublisher,WidgetConfigActivity,ZeroWidgetEntryPoint}.kt`、`supabase/migrations/20261204000100_calendar_events_sync.sql`、`web/src/{model,cloud-sync,store,settings-view,dialogs,views,app}.mjs`、`web/src/{app,settings}.css`；回归见 `core/common/CalendarEventScheduleTest.kt`、`data/calendar/GoogleCalendarSourceTest.kt`、`data/backup/ZeroBackupManagerTest.kt`、`domain/model/TagTreeAndHierarchyTest.kt`、`widget/WidgetCalendarTest.kt`、`web/tests/model.test.mjs`。
  * `feat/ui-redesign-base`（UI Preview 1–11）：`core/designsystem/ZeroActionPill.kt`、`feature/tasklist/{TaskListPane,AntiMisclickTaskCard,QuickInputCapsule}.kt`、`feature/folder/FolderTreePanel.kt`、`feature/calendar/CalendarPane.kt`、`feature/taskdetail/TaskDetailPane.kt`、`feature/execute/{ExecuteHostScreen,AtlasThemeView,AtlasMapboxSurface}.kt`、`feature/triage/TriageDeckOverlay.kt`、`feature/matrix/MatrixPane.kt`、`feature/settings/SettingsOverlay.kt`、`core/common/RecurrenceRule.kt`、`data/repository/TaskRepositoryImpl.kt`、`data/preferences/UserPreferencesRepository.kt`、`feature/main/{MainViewModel,ZeroAppRoot}.kt`、`app/src/main/res/values{,-zh,-ja,-ko}/strings.xml`、`web/src/{app,views,model,ui,quick-input,atlas-view}.mjs`、`web/src/{app,atlas,overlays}.css`。
  * v2.27.0 P1 核心增强：`data/local/dao/TaskDao.kt`、`data/repository/{TaskRepository,TaskRepositoryImpl}.kt`、`data/preferences/UserPreferencesRepository.kt`、`feature/tasklist/{WeeklyFocusCalibration,VaultReviewDialogs,TaskListPane,UndoCapsule}.kt`、`feature/folder/FolderTreePanel.kt`、`feature/taskdetail/TaskDetailPane.kt`、`feature/main/{MainViewModel,ZeroAppRoot,ZeroAdaptiveShell}.kt`、`web/src/{model,dialogs,views,app}.mjs`、`web/src/app.css`、`app/src/main/res/values{,-zh,-ja,-ko}/strings.xml`；回归见 `feature/tasklist/P1FeaturesTest.kt`、`web/tests/{model.test.mjs,browser-smoke.cjs}`。
  * v2.26.0 P0 账号生命周期、离线模式、通知与详情菜单：`supabase/migrations/20261202000100_p0_account_lifecycle_and_sync_cleanup.sql`、`supabase/tests/zero_p0_lifecycle.sql`、`core/notification/{ZeroNotificationHelper,ReminderScheduler,ZeroReminderReceiver}.kt`、`feature/focus/FocusTimerController.kt`、`feature/account/AccountEntry.kt`、`feature/settings/{AccountSettings,ManageTaskSharing}.kt`、`feature/taskdetail/TaskDetailPane.kt`、`data/cloud/{CloudAccountRepository,CloudTransport}.kt`、`web/src/{app,cloud-account,cloud-api,entry,views}.mjs`、`web/src/settings.css`、`app/src/main/res/values{,-zh,-ja,-ko}/strings.xml`；回归见 `CloudAccountTest.kt`、`FocusTimerControllerTest.kt`、`web/tests/browser-smoke.cjs`。
  * 账号与共享视觉统一及可靠性修复：`feature/account/AccountEntry.kt`、`feature/settings/{AccountSettings,ManageTaskSharing}.kt`、`feature/taskdetail/TaskDetailPane.kt`、`data/cloud/{CloudAccountRepository,CloudTransport}.kt`、`widget/TodayTasksWidget.kt`、`res/layout/widget_task_line.xml`、`web/src/{app,cloud-account,cloud-api,entry}.mjs`、`web/src/{entry,settings}.css`；回归见 `data/cloud/CloudAccountTest.kt`。
  * 项目图标由 `AntiMisclickTaskCard.kt` 中的 `TaskLocationBadge` 绘制。安卓矢量资源 `app/src/main/res/drawable/ic_task_project_branch.xml`，Web 等效图形在 `web/src/ui.mjs`。
  * 卡片归属计算与展示：`feature/tasklist/{TaskCardLocation,TaskListPane,AntiMisclickTaskCard}.kt`、`feature/calendar/CalendarPane.kt`、`web/src/{model,views,ui}.mjs`、`web/src/app.css`。回归覆盖 Android `TaskCardLocationTest`、`TaskCardGestureTest` 及 Web `model.test.mjs`、`browser-smoke.cjs`。
  * 已完成可见性：`data/preferences/UserPreferencesRepository.kt`、`feature/main/{MainViewModel,ZeroAppRoot,ZeroAdaptiveShell}.kt`、`feature/tasklist/{TaskListHierarchy,TaskListPane}.kt`、`feature/taskdetail/TaskDetailPane.kt`、`web/src/{views,app}.mjs`。回归见 `VaultVisibilityPreferencesTest.kt`、`TaskCardGestureTest.kt`、`web/tests/browser-smoke.cjs`。

  * 整理库筛选范围与结果计数见 `feature/tasklist/{TaskListPane,TaskListHierarchy,VaultReviewDialogs}.kt`、`web/src/{views,model,app}.mjs`。回归见 `TaskCardGestureTest.kt` 和 `web/tests/browser-smoke.cjs`。
  * 拖拽与撤销见 `data/repository/TaskRepositoryImpl.kt`、`domain/model/TaskPlacement.kt`、`data/local/dao/TaskDao.kt`。旧工作区修复见 `data/cloud/CloudAccountRepository.kt`、`web/src/{model,store}.mjs`；网页拖拽与标签见 `web/src/{task-gestures,views}.mjs`。回归见 `TaskAndTagRepositoryTest.kt`、`web/tests/{task-gestures.test.mjs,browser-smoke.cjs}`。
  * 共享图标见 `feature/tasklist/TaskSharingMark.kt`、`data/cloud/CloudAccountRepository.kt`、`web/src/{app,ui,views}.mjs` 和 `supabase/migrations/20261130061828_shared_task_indicators.sql`。
  * 四语快录按钮与点击区域回归见 `feature/main/VaultDrawerBackTest.kt` 和 `web/tests/theme-parity.cjs`。
  * 快速输入布局见 `feature/tasklist/QuickInputCapsule.kt`、`web/src/{quick-input.mjs,app.mjs,app.css}`；日语双栏缩高和大字号回归见 `VaultDrawerBackTest.kt`、`web/tests/theme-parity.cjs`。
  * 管理共享见 `feature/settings/ManageTaskSharing.kt`、`data/cloud/CloudAccountRepository.kt`、`web/src/{app,cloud-account}.mjs`、`supabase/migrations/20261130032537_manage_task_sharing.sql`；回归见 `supabase/tests/zero_manage_sharing.sql`、`LocalSupabaseAccountTest.kt`、`web/tests/browser-smoke.cjs`。
  * 任务分享入口和邀请表单见 `feature/taskdetail/TaskDetailPane.kt`、`feature/settings/ManageTaskSharing.kt`、`web/src/{app,cloud-account}.mjs`。回归见 `web/tests/browser-smoke.cjs`。
  * 独立账号入口见 Android `MainActivity.kt`、`feature/account/AccountEntry.kt` 与 Web `web/src/{entry.mjs,entry.css,cloud-api.mjs}`。浏览器回归见 `web/tests/browser-smoke.cjs`。
  * 原生桌面控件、跨尺寸发布、集合项点击、周月/日与账号快照见 `widget/{TaskWidgetPublisher,TaskWidgetFrame,TaskWidgetRemoteViews,WidgetNavigation,TodayTasksWidget,WidgetCalendar,WidgetWorkspace,WidgetConfigActivity}.kt` 和 `res/layout/widget_*.xml`；回归见 `widget/{WidgetNavigationTest,WidgetCalendarTest,WidgetCollectionTest,WidgetWorkspaceTest}.kt`。
  * 账号设置和站内邀请见 `cloud/`、`data/cloud/`、`feature/settings/AccountSettings.kt`、`web/src/cloud-account.mjs`。数据库迁移见 `supabase/migrations/`，公开注册与邀请权限见 `20261129183830_registered_accounts.sql`，双账号回归见 `supabase/tests/`。
  * 跨页布局规格见 `core/designsystem/ZeroModifiers.kt`、`web/android_theme.py`，分栏、列表和日历见 `feature/{folder,tasklist,calendar,matrix,trash}/`，执行、弹层和设置见 `feature/{execute,focus,triage,settings}/`。回归见 `VaultDrawerBackTest.kt` 和 `web/tests/theme-parity.cjs`。
  * 任务详情的分区、输入行、等宽时间栏和清单见 `feature/taskdetail/{TaskDetailPane,TaskPlanDialog,TaskChecklistSection}.kt`。网页见 `web/src/{views,app}.mjs`、`app.css`。布局和编辑回归见 `VaultDrawerBackTest.kt`、`TaskPlanRowTest.kt`、`web/tests/browser-smoke.cjs`。
  * Web / iOS：`web/android_theme.py`、`web/src/{app,views,execution,atlas-view,settings-view,overlays,quick-input,task-gestures,model,store,integrations,maps}.mjs`、`web/tests/theme-parity.cjs`、`app.css`、`sw.js`、`map-frame.html`；发布基线 `web/android-baseline`、`web/build.py`、`web/platform.md`、`web/tests/`、`vercel.json`、`.github/workflows/webapp.yml`。Vercel 项目 `zero2do` 随同仓库 `main` 部署到 https://zero2do.vercel.app 。
  * `feature/execute/AtlasThemeView.kt`（底部地点卡任务切换行）；回归用例 `feature/execute/AtlasTaskSelectorLayoutTest.kt`。
  * 本轮界面：`feature/tasklist/{TaskListPane,VaultReviewDialogs,QuickInputCapsule}.kt`、`feature/taskdetail/TaskDetailPane.kt`、`feature/calendar/CalendarPlanPicker.kt`、`feature/matrix/MatrixPane.kt`、`feature/settings/SettingsOverlay.kt`。
  * 交互保护：`feature/trash/TrashPane.kt`、`data/repository/TaskRepositoryImpl.kt`、`feature/focus/FocusTimerController.kt`、`feature/folder/{FolderTreePanel,SidebarTreeDrag,PlaceMapPickerDialog}.kt`、`widget/TodayTasksWidget.kt`。
  * 布局和数据回归：`feature/main/VaultDrawerBackTest.kt`、`feature/execute/AtlasChromeLayoutTest.kt`、`feature/focus/FocusTimerControllerTest.kt`、`data/repository/TaskAndTagRepositoryTest.kt`。
  * `feature/execute/AtlasMapSettingsSheet.kt`（地图选择和独立配置页）；回归测试 `feature/execute/AtlasMapSettingsLayoutTest.kt`（日语窄屏、大字号、配置保存及系统返回）。
  * `feature/execute/AtlasMapSettingsSheet.kt`、`domain/model/AtlasMapSettings.kt`、`data/preferences/UserPreferencesRepository.kt`（全局偏好与原 Key 兼容）；`feature/settings/SettingsOverlay.kt`、`feature/execute/AtlasThemeView.kt`、`MapNavigation.kt`（入口和导航）。
  * `feature/folder/TagPlaceConfigDialog.kt`、`PlaceMapPickerDialog.kt`、`core/geofence/AmapPlaceSearch.kt`、`PlaceSearchEngine.kt`（围栏选点、高德地点搜索、WGS84 和无 GMS 设备定位）。
  * `feature/taskdetail/TaskDetailPane.kt`（详情入口与打开网址）、`TaskChecklistSection.kt`（清单）、`TaskMarkdown.kt`（旧清单及链接解析）、`MarkdownPreview.kt`（预览和编辑时的网址入口）；回归测试 `feature/taskdetail/MarkdownChecklistTest.kt`、`TaskPlanRowTest.kt`。
  * `feature/taskdetail/TaskProjectMonthDialog.kt`、`TaskDetailPane.kt`、`feature/tasklist/AntiMisclickTaskCard.kt`、`TaskListPane.kt`（年月编辑和列表）；`TaskItem.kt`、`TaskDao.kt`、`ZeroDatabase.kt`、`ZeroBackupManager.kt`（存储、迁移及恢复）；`MainViewModel.kt`（排序）。
  * `feature/taskdetail/TaskDetailPane.kt`、`TaskPlanDialog.kt`（独立计划行和编辑界面）；回归测试 `feature/taskdetail/TaskPlanRowTest.kt`。
  * `feature/execute/AtlasAmapSurface.kt`（高德加载、坐标转换和覆盖物）、`AtlasMainlandBoundary.kt`、`res/raw/atlas_mainland_boundary.json`（Natural Earth 本地区域判断）、`AtlasThemeView.kt`（镜头交接）、`AtlasMapSettingsSheet.kt` 和 `domain/model/AtlasMapSettings.kt`（Key 和隐私选项）；回归测试 `feature/execute/AtlasMainlandBoundaryTest.kt` 与 `data/preferences/AtlasMapPreferencesTest.kt`。
  * `feature/execute/AtlasMapboxSurface.kt`（Mapbox 栅格影像、样式切换、镜头留白与重试）；回归测试 `feature/execute/AtlasMapboxImageryTest.kt`。
  * `feature/execute/AtlasThemeView.kt`、`ExecuteHostScreen.kt`（折叠屏顶栏、地图工具条和底部区域测量）；回归测试 `feature/execute/AtlasChromeLayoutTest.kt`。
  * `core/common/TaskSchedule.kt`、`feature/main/MainViewModel.kt`、`core/notification/ZeroReminderReceiver.kt`、`widget/WidgetTaskQueryEngine.kt`（计划和截止字段分离，统一当天及逾期范围）。
  * `feature/tasklist/QuickInputCapsule.kt`、`VaultReviewDialogs.kt`、`TaskListPane.kt`（快录计划、已保存筛选入口、连续批量操作）。
  * `feature/calendar/CalendarPlanPicker.kt`、`CalendarPane.kt`（空白时段选任务和时间块编辑）；`feature/triage/TriageDeckOverlay.kt`、`data/preferences/UserPreferencesRepository.kt`（常用文件夹）；`feature/main/ZeroAppRoot.kt`（分享保存提示）。
  * `data/backup/ZeroBackupManager.kt`、`feature/settings/SettingsOverlay.kt`（恢复差异预览、确认和设备恢复点）。
  * `domain/model/TaskItem.kt`、`data/local/ZeroDatabase.kt`、`data/repository/TaskRepositoryImpl.kt`、`core/common/RecurrenceRule.kt`（提醒开关、循环锚点、计划日期及时间块）。
  * `feature/taskdetail/TaskPlanDialog.kt`、`domain/model/RunwayQueueBuilder.kt`、`feature/execute/AtlasThemeView.kt`、`feature/calendar/CalendarPane.kt`（计划、立即执行、地图任务范围和日历）。
  * `feature/tasklist/VaultReviewDialogs.kt`（组合筛选、批量和本周回顾），`feature/focus/FocusTimerController.kt`（专注恢复），`InboxShareActivity.kt`、`core/common/SharedTaskImage.kt`（系统分享离线收集）。
  * `feature/triage/TriageDeckOverlay.kt`（入选原因、本轮跳过和结束提示）、`feature/main/MainViewModel.kt`（会话队列与归类失败重试）、`ZeroAdaptiveShell.kt`、`ZeroAppRoot.kt`（界面状态和回调）；回归测试 `feature/main/MainViewModelStateTest.kt`。
  * `feature/execute/AtlasMapStyles.kt`（Google 夜间黑灰配色）、`ExecuteHostScreen.kt`、`feature/main/ZeroAdaptiveShell.kt`（ATLAS 夜间加载背景）。
  * `feature/main/ZeroAdaptiveShell.kt`（窄屏和折叠双栏抽屉的系统返回）；回归测试 `feature/main/VaultDrawerBackTest.kt`。
  * `feature/execute/AtlasMapboxSurface.kt`（按 `ZeroAppRoot.kt` 提供的语言配置调用 Mapbox SDK）；回归测试 `feature/execute/AtlasMapboxLanguageTest.kt`。
  * `feature/execute/AtlasMapSettingsSheet.kt`、`ExecuteHostScreen.kt`（主题选择入口）；`domain/model/AtlasMapSettings.kt`、`data/preferences/UserPreferencesRepository.kt`（地图偏好）；`feature/execute/AtlasMapboxSurface.kt`、`AtlasMapCamera.kt`（Mapbox 原生地图和共用镜头）。
  * `feature/execute/AtlasThemeView.kt`、`AtlasStartupCamera.kt`（ATLAS 首帧与迟到定位）；回归测试 `feature/execute/AtlasStartupCameraTest.kt`。
  * `feature/folder/FolderTreePanel.kt`、`SidebarTreeDrag.kt`、`SidebarTreeDropTargets.kt`（侧栏抓手、预览与落点判定）；触感复用 `core/designsystem/ZeroHaptics.kt`
  * `feature/folder/FolderDialogs.kt`、`feature/main/ZeroAdaptiveShell.kt`（文件夹和标签长按菜单）
  * `data/repository/FolderRepositoryImpl.kt`、`TagRepositoryImpl.kt`、`data/local/dao/TagDao.kt`（事务内排序与换层级）
  * 拖动回归测试：`feature/folder/SidebarTreeGestureTest.kt`、`SidebarTreeDropTargetsTest.kt`、`data/repository/FolderRepositoryTest.kt`、`TaskAndTagRepositoryTest.kt`
  * `data/backup/ZeroBackupManager.kt`（事务内读取备份快照、恢复前按版本校验）
  * `feature/main/MainViewModel.kt`、`ZeroAdaptiveShell.kt`、`ZeroAppRoot.kt`（AI 会话与回调绑定）
  * `core/geofence/GeofenceSyncController.kt`（串行刷新围栏注册；移动标签入口在 `MainViewModel.kt`）
  * `feature/tasklist/TaskListHierarchy.kt`、`feature/main/ZeroAdaptiveShell.kt`（右滑层级、筛选任务菜单和撤销入口）
  * `feature/folder/TagPlaceConfigDialog.kt`、`feature/taskdetail/TaskDetailPane.kt`（完整地点与 3 km、2 小时负荷）
  * `data/local/dao/TagDao.kt`、`domain/model/TagTreeBuilder.kt`（同级标签排序）、`data/repository/TaskRepositoryImpl.kt`（循环跳过与事务撤销）
  * `feature/execute/AtlasThemeView.kt`（地点任务卡 300ms 长按与取消）
  * 回归测试：`data/backup/ZeroBackupManagerTest.kt`、`feature/main/MainViewModelStateTest.kt`、`feature/execute/AtlasHoldGestureTest.kt`（位于 `app/src/test/java/com/zero/todo/`）。发布时已修复 `MainViewModelStateTest.kt` 的退出竞态，关闭 Room 前等待 ViewModel 协程结束。
* **v2.16.0 发布涉及的核心文件**：
  * `core/geofence/GeofenceSyncController.kt`（`effectiveTriggerMode` / `shouldTriggerTask` / `aggregateModeForGeofence`）
  * `core/geofence/ZeroGeofenceReceiver.kt`（触发时按任务过滤 + 冷却）
  * `feature/taskdetail/TaskDetailPane.kt`（地点触发时机 4 段选择器）
  * `feature/folder/TagPlaceConfigDialog.kt`（地点标签配置弹窗）
  * `feature/execute/AtlasThemeView.kt`（ATLAS 光晕与动效）
  * `feature/ai/AiAssistantDialogs.kt`（AI 提取/拆解及预编辑）
  * `feature/tasklist/QuickInputCapsule.kt`（快速输入、语音识别回填）
* **卡点 / 已知问题**：
  * 推送最多回补 60 分钟。旧模板若已经丢失子任务日期偏移，需要从仍有日期的原项目重新保存。
  * 设备日历间的移动在本机单次事务中完成。带邀请、单独修改的重复实例或服务商专属字段的日程需要原日历应用管理。
  * 网页通过 .ics 导入外部日历，原件由用户确认导入后删除。Android 写入设备日历后的云端同步由目标账户负责。
  * `v2.33.0` 起每任务最多支持 5 条提醒并已接入后台 Web Push（5 分钟定时调度）；Android 实际送达依赖系统通知与精确闹钟权限，iOS 网页推送需先「添加到主屏幕」并授权通知。
  * 分期规则保存在当前设备的工作区。无年度的标题跨年遇到同名任务会打开已有项；需区分不同年度时可在标题添加年度。
  * 常驻更新入口从本次网页发布起可用。此前停在 v2.29.0 的 Chrome 标签已通过原有更新按钮切到 v2.30.3，并在账号页确认实时同步恢复。
  * 月历动效的触感和流畅度仍待日语折叠屏真机复核。
  * v2.30.0 会在发送请求前因旧快照缺少 `calendarEvents` 而报通用连接错误。已在 v2.30.1 修复，截图设备的首次同步时间待实机核对。
  * 本机构建提示：磁盘剩余空间偏紧，运行 Gradle 需加 `--no-daemon --no-build-cache --max-workers=4`（避免重新膨大 `~/.gradle/caches/build-cache-1`）；运行 Web `theme-parity.cjs` 需先以 `python3 -m http.server 4178 --directory web/dist` 起服务，并传 `NODE_PATH=/private/tmp/zero-2301-ci/node_modules`、`PLAYWRIGHT_BROWSERS_PATH=/private/tmp/zero-2301-ci-engines`、`CHROME_PATH="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"`。
  * 任务归属以模拟任务树、原生 Compose 和浏览器验证，日语折叠屏实机的新版项目图标、长项目名及大字号换行留待复核。ATLAS 长按取消用例在首次组合构建中偶发失败，单独复查与完整重跑通过。
  * 已完成可见性使用构造的任务树验证；用户设备上的日语折叠屏操作留待实机验收。

  * 用户 J+ 工作区的实际任务数需在其设备上核对。
  * 旧记录没有保存文件夹为空的原因。升级仅为有可见已归类祖先的空白子任务补齐文件夹。
  * 离线时显示本账号上次同步的共享标志。
  * 快录按钮随栏宽重新排版。截图设备上折叠、展开和第三方分体键盘的过渡待真机核对。
  * 旧版「分享任务」只显示邀请表单。v2.25.2 在打开时读取名单，离线时显示读取失败并可重试。
  * 撤权立即改变服务端访问范围。离线设备需联网同步后才能更新本地任务；已导出的备份无法远程收回。
  * Android 9/14 宿主回归和 Android 11 Launcher3 模拟器均已验证。单一布局只提交变化项；桌面要求不同尺寸使用不同布局时会提交整组尺寸。用户实际厂商桌面的动画与系统大字号仍待实体设备复核。
  * 东京 Supabase Free 项目 `zero` 使用已验证邮箱和个人资料授权。旧账号、离线修改、邀请与成员关系可继续使用。临时账号的托管库权限回归在事务内回滚。
  * 托管 Auth 已开启自助注册和邮箱确认，注册与登录邮件均使用六位验证码。新地址的实际公网收件仍待用户验证。
  * 跨页版式使用原生 Compose 渲染和真实浏览器核对。原始截图与同尺寸对照在本机 `outputs/layout-v2.23.5/`。物理折叠、展开时的过渡和厂商输入法的可用高度仍待真机验收。
  * 日语原生双栏和手机网页的前后对照见本机 `outputs/task-detail-v2.23.4/`。实体设备的软键盘滚动和焦点待验收。
  * 界面对照采用项目保存的安卓 Compose 渲染图，iOS 自动化使用 WebKit 手机视口。iPhone 主屏安装、真实地图令牌、WebDAV/AI 账户和跨域设置仍需相应设备或服务验收。浏览器提醒及地点监测在前台运行；Android 桌面组件、后台围栏和系统日历读取依赖安卓系统。两端任务数据可通过 JSON/WebDAV 转移。
  * 发布时未连接 Android 真机。折叠屏上任务选择器的触控、桌面小组件撤销、TalkBack 移动目录、输入法展开和大陆在线底图仍待实测。
  * 地图选择、配置页和按返回回到供应商列表仍待日语折叠屏真机核对。
  * 高德原生地图、搜址、跨省和边界内外切图、Android 外部跳转待 ARM 设备和中国大陆网络验收。后台围栏监测继续使用 Google Play Services 或 Android 系统定位，选点和搜址遵循全局地图设置。
  * 备注的浏览器跳转、软键盘开启时的入口位置和清单操作待日语折叠屏真机验收。
  * 项目月选择器与列表在日语折叠屏真机上的显示和触控仍待验收。
  * 作业计划的日语详情窄栏与大字号由布局回归用例覆盖，待折叠屏真机核对编辑弹窗与系统日期、时间选择器。
  * 高德在线底图和坐标对齐待 ARM 真机验收。高德 Android SDK Key 必须绑定 `com.zero.todo` 的 APK 签名。地图加载失败可回到偏好地图并从顶栏重试。
  * ATLAS 顶栏已有日语 320dp、700dp 和大字号布局回归用例。待折叠屏真机核对日夜底图、底部地图标识，以及任务卡切换到快录或撤销时的位置。
  * 日视图排程、快捷归类和分享保存提示待日语折叠屏真机验收。
  * v2.20.0 的通知投递、应用重启后恢复、系统分享的 URI 授权及新版 ATLAS 行为待日语折叠屏真机验收。旧循环任务用迁移时的当前截止日期建立锚点。
  * 30 秒卡片整理待日语折叠屏真机验收，覆盖跳过最后一张、归类逾期任务以及关闭重开后的恢复。
  * Google 地图夜间配色待折叠屏真机验收，重点检查 3D 建筑层次、日文地名、河流和焦橙光晕。
  * VAULT 侧栏返回修复待窄屏与折叠双栏真机手势验收。
  * Mapbox 在线底图待用有效公开令牌在折叠屏验收。检查标准和卫星互切、镜头是否留在当前位置、卫星影像日夜模式、断网后的重试，以及中英日韩地名、任务点、路线与版权按钮。
  * ATLAS 启动镜头待折叠屏真机验收，覆盖定位快速返回、定位晚到、未授权和手动拖图四种情况。
  * 文件夹与标签拖动待折叠屏真机验收。重点检查插入线、目标高亮、靠边滚动，以及抓起和切换有效落点时的轻振是否随全局开关启停。

## 5. 核心约束（绝对不能忘的规矩）
* **UI / 设计规范**：
  * 哑光黑 `#09090B` / 冷纸白 `#F7F7F9` 底色、`0.5.dp` 细线、等宽数字 `tnum`；常规主题强调色仅限 `ZeroColors.kt` 中 `SlateBlue`/`Monochrome`/`Sage`/`WarmClay`，**禁止回退到 `#FF4D00` / `#00E5FF` 霓虹色**（ATLAS 主题的焦橙光晕是用户明确要求的例外）。
  * 动效要“连贯、有呼吸感、不浮夸”：光晕必须无边界、边缘羽化、连续渐变无断层，不要颗粒“子弹”式流光或生硬闪烁。
  * 触控目标 `44–54.dp`；行尾不要塞小图标，用 `···` / 长按菜单；中等宽度（600–840dp）**绝不**把目录树竖向堆叠在任务列表上方。
* **代码规范**：
  * **禁止硬编码用户可见文案**，所有文案必须同时加入 `values` / `values-zh` / `values-ja` / `values-ko` 四个 `strings.xml`，占位符一致（`LocalizationCompletenessTest` 会卡住）。
  * 保持现有目录结构，不要大面积重构未提及的文件；`MainViewModel.kt` 很大，按需定位读取。
  * Robolectric + Room 异步测试：不要把 `runTest` 虚拟时间和 `withTimeout` 混用，参照 `MainViewModelStateTest.kt` 用 `runBlocking` + `Dispatchers.setMain(Dispatchers.Default)`。
* **其他雷区**：
  * **不要修改** `app/build.gradle.kts` 中 release 的 `signingConfig = signingConfigs.getByName("debug")`（保证用户设备原地升级不丢数据）。
  * 数据库变更必须：`version` +1、新增无损 `Migration` 并在 `DatabaseModule.kt` 注册、导出新 schema json、`ZeroBackupManager.kt` 向下兼容旧备份。**禁止** `fallbackToDestructiveMigration()`。
  * **绝不提交** `local.properties` 或任何 `AIzaSy` 开头的 Maps API Key（提交前执行 `git diff --cached | grep -E 'AIzaSy[0-9A-Za-z_-]{30,}'` 确认无输出）；不要暂存 `.codex-attachments/`、`.kotlin/`。
  * 发布门户：**不要**在 `/Users/wushengyin/Desktop/VC/release-portal`（iCloud 桌面）里执行 git push/fetch，必须 clone 到 `/tmp/app-hub-push` 修改 `data/apps.json` 后推送并删除临时目录。

## 6. 下一步计划（新对话直接从这里开始）

Antigravity 三批 #01–#14 均已修复。后续可用 iPhone 主屏 PWA 实机验收锁屏提醒送达。复核明细见本地 `outputs/antigravity-review-v2.33.0-reply.txt`。

* **已备原型 · 新功能介绍浮窗（待用户唤起时再实装）**：已完成基于 ZERO 真实界面（深/浅主题、4 强调色、手机/折叠屏双栏、v2.33.0 虚构示例任务）的 4 套新功能介绍卡片浮窗交互原型（`zero-feature-cards-preview.html`，位于会话 `98b7490e-5503-4e4e-9b9d-0054d40409a2` artifact 目录）：**A 居中精密卡片 / B 底部抽屉+真实界面聚光灯 / C 场景锚点气泡 / D 整理风可滑卡栈**。当前仅做原型验证、未改动生产代码；后续用户提及“新功能介绍浮窗 / 卡片原型”并选定方案后，再按双端同步实装到 Android（Compose）与 Web（PWA）。

优先在 Android 上用两个真实 Google 账号创建一条带两次提醒的个人重复测试日程。从系列中段打开，在备注下方展开「移动到其他日历」，将日程从 A 移到 B。同步后在另一台设备确认仅 B 有整组日程、首期日期和两次提醒均正确，再反向移回 A，复核归属及实际通知送达。

用日语折叠屏的住民税任务续建一期，设好截止日后复核厂商后台实际送达的通知。

在日语折叠屏用实际发注单复核软键盘粘贴多行，以及系统剪贴板与供应商聊天之间的交互。

在日语折叠屏复核「通知」换行及系统通知授权。以 2027-02-01 的仅日期任务切换「7日前」「14日前」，核对默认上午 9 点分别落在 1 月 25 日及 1 月 18 日。

在日语折叠屏的「住民税」打开「令和8年度第4期 → 次の回を作成」，首次输入每年 4 期，确认新任务的父项、全角数字和手动设置截止日。

下次发布网页时，可在设置点「强制更新」验证跨线上版本升级；已覆盖 Chrome 桌面与 iPhone 尺寸 WebKit 的双版本切换。

在折叠屏安装 v2.30.3，点开有多条日程的日期，连续跨周点选后收起，核对显示日期、列表滚动和实机动效。随后进入「今日」调出键盘并折叠、展开，核对六个按钮的排布、连续输入的选中状态和输入后的 AI 入口。进入「アカウントと同期」点「今すぐ同期」，核对最近同步时间及另一端收到的离线编辑。

在日语折叠屏升级到 v2.25.13 后，按以下场景验收。此前的网页截图使用本地示例任务，用户设备上的实际任务数和归属需在真机查看。

* 在 J+ 打开「仕様確認」和「物件申込み」所在的列表，检查父项目名前的三个小圆点在浅色、深色和常用字号下是否清晰。再到「今日」核对独立任务的文件夹、同名项目的区分和长名称在窄栏的显示。
* 在同一文件夹依次切换全部、未完成和已完成，核对行与计数。重启后检查全局隐藏偏好，在项目内临时展开已完成项；核对「物件申込み」的文件夹以及跨项目拖拽后的归属和撤销。
* 在用户实际使用的厂商桌面连续翻日、翻周、切换列表与日历，再完成和撤销任务。重点观察桌面是否跟着刷新，以及原内容是否短暂变白。Android 11 Launcher3 的新旧版本对照见第 4 节。
* 在折叠屏「今日」左栏调出分体键盘，核对输入行、日期换行与保存。用两台设备复核共享图标的小字号辨识度、父子任务分别分享、已有成员与待接受邀请，以及接受、撤回、移除和离线后重连的可见性。

每项功能或修复做完并验证后，在同一轮发布到现有 APK 下载渠道和网页版。所有功能完工、首次上架应用商店前，与用户统一审查各开关和操作入口的一致性、便利性和效率。入口评估记录：详情右上角文本「完了 / Done」已在 v2.26.0 从顶栏移除，保留列表勾选，并在详情 `···` 更多菜单首项提供明确的完成/恢复操作。后续功能路线图：**`feat/ui-redesign-base`（Preview 1–14）已合并回 `main` 并正式发布 `v2.30.0`**（含开放画布改版、苹果式分周日历、周起始日设定、ZERO 独立跨端日程与 Android 系统日历双向读写、Google Places API (New) 搜址与实时联想）；后续请在真机完成 Google Places 联想、系统日历双向写入与折叠屏 UI 的最终验收，再视需要推进应用商店上架前总览审查。

0. 后续界面按当前 Android Compose 原样移植，对照 NOW、VAULT 及弹层；同步实现 Web / iOS 行为、增加回归并刷新 `web/android-baseline`。运行两端测试，推送后核对 Web 生产域名。Web 单独修复沿用 Android 基线版本。
1. 优先复核截图中的 ATLAS 场景。在日语折叠屏外屏选两个都有截止日期的地点，一个有一项任务，另一个有两项。来回切换，检查选择器与完成按钮上下对齐。点标题应打开详情，点箭头应只翻页，长按完成应作用于当前显示的任务。
2. 使用 v2.24.1 在折叠屏上核对目录和列表顶栏、日历月周日切换、快录与日程的边线；在任务详情切换默认及放大字号，检查时间栏换行和各分区边线。打开长标题任务，就地更改优先级、计划、截止和预计耗时，滚动填写备注和清单，检查软键盘收起后的位置。再核对外屏抽屉和展开双栏的返回手势、文件夹与标签拖动和长按、筛选后批量改期、清单首屏、桌面撤销及 TalkBack 换层级。核对修改围栏半径和实际导航客户端。
3. 在折叠屏上验收 ATLAS 的 Mapbox 卫星影像和样式切换，覆盖日夜模式、改语言、断网后重试及保持镜头。再验收 Google 夜间配色、冷启动首帧、定位晚到时居中、光晕和地点通知。
4. 发布新版本时按流程：`app/build.gradle.kts` 递增 `versionCode`/`versionName` → 运行测试与 `assembleRelease` → 复制通用 APK 到 `/tmp/ZERO-v<VER>-release.apk` → 用 `-PzeroArm64Only=true` 另构建 `/tmp/ZERO-v<VER>-arm64.apk` → 校验两包与各自的 `shasum -a 256` → 推送 `main` → `gh release create v<VER> ... -R shynw1983/zero` 同时上传两包 → 在 `/tmp/app-hub-push` 更新 `data/apps.json`（`latestVersion`、`updatedAt`、`fileSize`、`fileName`、`downloadUrl`、`sha256`、`downloads` 的通用与 ARM64 项、`releases` 头部插入中文更新说明）→ 推送并验证 HTTP 200。
5. 每次发布或改动数据库/架构后，同步更新本文件与 `AGENTS.md` 的版本号、数据库版本及关键文件说明。

> 交接规则见 `AGENTS.md` 第 0 节：新对话开局自动先读本文件；每完成并提交一项工作即刷新本文件；用户说「交接」时立即更新、提交并推送。
