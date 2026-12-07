# ZERO Project Engineering Rules & Handoff Guide (AGENTS.md)

## 0. Conversation Handoff Protocol (MANDATORY)
1. **New conversation start**: Before doing anything else, read the root `CONTEXT.md` first. Do NOT scan the whole project; read only the files listed in its "当前涉及的核心文件" / key-file sections, on demand. Ignore `build/`, `.gradle/`, `.kotlin/`, `.codex-attachments/`.
2. **Auto-refresh after every completed unit of work**: Whenever a feature, fix, or release is finished and committed, refresh `CONTEXT.md` in the same turn — update「已完成功能」「当前涉及的核心文件」「卡点 / 已知 Bug」「下一步计划」(and version/DB version if changed) — keep it concise, and commit it together with (or right after) the code change.
3. **"交接" keyword**: When the user says “交接” (or “handoff”), immediately update `CONTEXT.md` following its existing template to reflect all work in the current conversation (including uncommitted in-progress work and blockers), commit and push it, then confirm briefly.
4. Keep `AGENTS.md` and `CONTEXT.md` consistent (version numbers, DB version, key file paths).

## 1. Current Product Baseline (ZERO v2.33.3 — Source of Truth)
> **IMPORTANT**: `docs/PRD.md` reflects the initial v1.0 draft and is **outdated** on visual accents and layout. Always treat the current `v2.33.3` codebase, the rules below, and the root `CONTEXT.md` handoff guide as the authoritative source of truth.

- **Aesthetic & Palette (NO Sci-Fi Neon)**:
  - Keep the Matte Obsidian Dark (`#09090B`) / Cool Paper Light (`#F7F7F9`) bases, `0.5.dp` hairline borders, and tabular monospace numbers (`tnum`).
  - Use the 4 calm, Dark/Light-adaptive accents in `ZeroColors.kt`: `SlateBlue` (default), `Monochrome`, `Sage`, `WarmClay`. **Do NOT revert to `#FF4D00` / `#00E5FF` neon colors.** (Sole user-approved exception: the ATLAS execution theme's borderless burnt-orange `0xFFE54300` gradient glows in `AtlasThemeView.kt` — keep them seamless, feathered, and calmly "breathing", never hard-edged or bullet-like.)
  - System status bar and navigation bar icon contrast MUST dynamically follow `isDarkTheme` (`ZeroAppRoot.kt` via `WindowCompat.getInsetsController`).
- **Dual-State Core Architecture (`NOW` ⇄ `VAULT`)**:
  - Folders organize items. A project is represented by a top-level task and its descendants. An optional project start month belongs to that task. In All and folder lists, only dated top-level tasks show the month. Reparenting preserves the saved value for later promotion. Nesting a task files its branch in the new parent’s folder. Reordering siblings and promotion to the root keep the current folder.
  - VAULT task cards identify a subtask by its top-level project. Use the folder for top-level or standalone tasks, omit the current folder, and qualify same-named projects in different folders when both appear in the list. Use distinct project and folder icons.
  - Bottom `48.dp` tactile switcher toggles between `WorkspaceMode.NOW` (`feature/execute/ExecuteHostScreen.kt` hosting the swappable execution themes `MonolithThemeView.kt` / `RunwayThemeView.kt` / `AtlasThemeView.kt` — single active task card, 0.3s hold-to-complete, guilt-free skip, First Tiny Step -> Forward Momentum Stopwatch flow, Day Capacity Ruler) and `WorkspaceMode.VAULT` (infinite folder tree, calendar, matrix, tags, trash, global search, sort).
  - Full-screen `TriageDeckOverlay.kt` ("30s Triage") clears Inbox & Overdue backlog via single-card swipe/buttons.
  - Triage cards show why each task is included. Skipping and successful filing advance the current session. Skipped tasks and tasks that are still overdue can reappear in a new session.
  - Numbered installments use local title rules across all four languages. Preserve numeral formatting and unrelated numbers. Confirm annual counts and ambiguous formats per series in the active workspace. Create an undated sibling with the previous tags, priority, estimate, first step, location trigger and reminder rule. Resolve its alarm when a deadline is set. Opening an existing occurrence preserves its own settings.
  - Checklists share task description Markdown. Keep item order stable on completion, preserve note text and code fences, and reuse the full checklist as an unchecked sibling. Quantity suffixes and multiline entry work offline across all four languages.
  - Task deadline reminders support one, seven and fourteen local calendar days in advance. Use the configured all-day clock for date-only tasks, and the deadline clock for timed tasks.
  - Tasks have a work plan separate from the deadline. VAULT can send a task directly into NOW, set a calendar time block, and review or update multiple tasks.
  - Triage planning and VAULT planning share plan dates. The temporary NOW action leaves the stored plan and deadline intact. Timed deadlines can become overdue during the current day.
  - Global map settings in `feature/execute/AtlasMapSettingsSheet.kt` cover ATLAS and geofence setup. Keep the three provider choices together and open each provider’s configuration separately. Google Maps uses a bundled key (also powering Google Places API (New) search & live autocomplete outside mainland China, falling back to `Geocoder`/Nominatim if unactivated). Mapbox supports Standard and Satellite styles, with a public token entered in settings. AMap uses an Android SDK key and consent. Automatic mainland switching is enabled by default. Store place coordinates in WGS84 across providers.
- Existing ZERO events can move to writable device calendars, including Google. Write the event and reminder together before retiring the ZERO source. Saved events expose calendar moves below notes. Move personal device events between accounts using one Calendar Provider batch with the series anchor and all reminders. Delegate invitations and provider-managed event data to the calendar app. Browser and iOS users can expand the export action below notes and save one .ics file.
- **Multi-Form-Factor Layout (`ZeroAdaptiveShell.kt`)**:
  - **Compact (<600dp)**: Single pane + left modal drawer (`ListDetailPaneScaffold`).
  - **Medium (600–840dp, unfolded foldable)**: **Smart Dynamic Full-Height Two-Pane** — when no task is selected: `[Full-Height Folder Tree | Full-Height Task List]`; when a task is selected: `[Full-Height Task List | Full-Height Task Detail]` + left modal drawer. **NEVER vertically stack the folder tree above the task list.**
  - **Expanded (>840dp, tablet)**: Persistent 3-pane layout + hardware keyboard shortcuts (`Ctrl/Cmd+N`, `Ctrl/Cmd+F`, `Ctrl/Cmd+,`, `Ctrl/Cmd+1..5`, `Esc`).
- Apply current-list filters to the complete displayed project branches in All, Inbox and folder views. Count matching tasks in the filtered list header.
- VAULT list controls adapt to the width of their own pane. Place editable priority beside the detail title, followed by plan, deadline and estimate. Task completion/reopening lives in the list checkboxes and at the top of the Task Detail `···` overflow menu (not as a separate top-bar text button), alongside task/project subtree duplication. Keep notes (with manual photo add/replace/remove controls), first step, checklist and nested tasks directly accessible in this order, including for empty tasks. VAULT supports multiple named saved filter views in the sidebar/filter dialog, and weekly reviews include estimated-vs-actual focus time calibration and per-project focus distribution while keeping folder classification and top-level task projects distinct.
- In task details, give plan, deadline and estimate equal space, switching to stacked rows when the pane or font size requires it. Align section titles and editor edges to the same 16dp gutters. Use 44dp section headers and at least 48dp for editor rows.
- Align adjacent single-row VAULT headers with 44dp controls and 7dp vertical padding. Use the same 16dp horizontal inset for the list, calendar, and their quick-entry docks. Let calendar navigation and segmented choices use separate rows when the pane width or font scale requires it. In quick capture, keep the title and voice/save controls in their own bordered row. Let the planning shortcuts fill the pane width. Measure localized captions, tighten spacing and use labeled icons as width decreases. Wrap when a single row cannot preserve 44dp touch targets and readable day labels.
- Android task widgets use native scrollable lists, a Monday-first seven-column week with task titles under each date and a month grid on larger widgets. Read the account and its tasks together. Bind completion and undo to the displayed workspace. Keep launcher controls and the collection stable across modes. Apply relative navigation to persisted per-widget state and use explicit broadcast pending intents for in-widget controls and collection items. Keep the native shell stable and send partial updates for single-layout hosts.
- **Touch Ergonomics & Anti-Misclick**:
  - Minimum interactive touch targets: **`44–54.dp`** on mobile/foldable controls. Do NOT cram tiny `22.dp` action icons into row ends; use overflow `···` / long-press action menus (`FolderActionMenuDialog`, `TagActionMenuDialog`).
  - VAULT folder and tag rows use a shared 48 x 44dp drag handle (`SidebarTreeDrag.kt`). Row edges insert at the target level, row centers nest, and the section header promotes to the top level (`SidebarTreeDropTargets.kt`).
  - The drag handle is the sidebar entry point for ordering and reparenting folders and tags. Picking up a row or reaching a new valid drop target uses the app's haptics setting.
  - Preserve strict anti-misclick mechanics (`AntiMisclickTaskCard.kt`, scroll lock, 0.3s hold / 30% damped swipe, 3s Undo capsule, folder/tag delete confirmation dialogs).

---

## 2. Mandatory 4-Language Localization Rule (EN / ZH / JA / KO)
ZERO ships with complete, native 4-language UI support:
- English (`app/src/main/res/values/strings.xml`) — default fallback
- Simplified Chinese (`app/src/main/res/values-zh/strings.xml`)
- Japanese (`app/src/main/res/values-ja/strings.xml`)
- Korean (`app/src/main/res/values-ko/strings.xml`)

Whenever adding or modifying ANY feature, screen, dialog, snackbar/capsule, widget, or formatter:
1. **NEVER hardcode user-facing copy** in Kotlin/Compose files or ViewModels. Always declare string keys in `strings.xml` and read them via `stringResource(R.string.*)` or `context.getString(R.string.*)`.
2. **ALWAYS add translations simultaneously to ALL 4 resource files** (`values`, `values-zh`, `values-ja`, `values-ko`) in the same commit/turn, preserving exact format placeholders (`%1$s`, `%1$d`, etc.).
3. Pure-Kotlin date/time or recurrence formatters (`core/common`) must support all 4 locales (`en`, `zh`, `ja`, `ko`) via an explicit `locale: Locale` parameter.
4. `LocalizationCompletenessTest` automatically fails `testDebugUnitTest` if any key or format placeholder is missing or mismatched across the 4 languages.

---

## Account access and sharing (v2.29.0)

- Android and Web open a dedicated email-code sign-in and registration screen, or let the user explicitly choose local-only offline mode from the entry screen (switching back to sign-in anytime in Settings). Web keeps verified sessions across closed tabs via `localStorage`. Registration requires a verified email and a unique nickname. Existing accounts without a nickname complete their profile once, and signed-in users can update their nickname in Settings → Account & sync (`zero_update_nickname`) or permanently delete their account (`zero_delete_account`).
- Bind Android WebDAV credentials, jobs and restore confirmations to the active workspace. Keep shared comments and activity when restoring a personal backup. Bind Web Push delivery to the active browser subscription and its account.
- Keep guest data and per-account edits separate. The signed-in owner can copy existing device data in Settings → Account & sync. Sign-out locks the workspace, widgets and notification actions.
- During an upgrade, compare pending edits against the stored sync baseline. Older account and guest workspaces can predate the calendar events collection.
- Share from the selected task’s detail actions. Exact nickname or email lookup (`zero_find_recipient`, rate-limited to 20 queries per 10-minute window) reveals a nickname. Send by the confirmed account ID. The recipient accepts the invitation inside ZERO. Each grant covers the selected branch and future descendants and preserves the owner’s original hierarchy.
- Task detail → Share task and Manage sharing both list the owner, direct and inherited grants, and pending invitations. Only the owner can withdraw or remove a grant, at its source task, while non-owner collaborators can leave a shared branch themselves (`zero_leave_task_access`). Preserve overlapping grants.
- Show a small people icon beside task titles when an accepted grant covers that task. Include inherited grants and keep the icon while any grant still applies.
- Keep SMTP and privileged keys outside the clients. See `cloud/` and `supabase/migrations/` for configuration, account profiles, synchronization and invitation permissions.

## 3. Local Build, Test & Database Migration Rules
- **JDK 17 & Android SDK on this Mac**:
  - Default `PATH` has no `java`; ALWAYS prefix Gradle commands with `JAVA_HOME=/opt/homebrew/opt/openjdk@17`:
    ```bash
    JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew testDebugUnitTest assembleRelease
    ```
  - Android SDK is at `/Users/wushengyin/Library/Android/sdk` (`compileSdk = 35`, `minSdk = 26`).
- **In-Place Upgrade Signing**:
  - `app/build.gradle.kts` signs `release` builds with `signingConfigs.getByName("debug")` (using local `~/.android/debug.keystore`). **Do NOT change `signingConfig`** so installed APKs on the user's Android devices always upgrade in-place without losing data.
- **Room Database & Backup Compatibility**:
  - v2.33.3 uses Room **`version = 12`** with `MIGRATION_1_2` … `MIGRATION_11_12` (schema `app/schemas/com.zero.todo.data.local.ZeroDatabase/12.json`) and `ZeroBackupManager.CURRENT_SCHEMA_VERSION = 10` supporting restoring v1–v10 backups.
  - Any schema change MUST increment `version`, add a lossless `Migration` registered in `DatabaseModule.kt`, export the new schema JSON, and update `ZeroBackupManager.kt` backward-compatibly (supporting JSON backups from v1 onward). **NEVER enable `fallbackToDestructiveMigration()`.**
- **Robolectric + Room Async Tests**:
  - Do NOT combine `runTest` virtual time with `withTimeout` when awaiting Room Flows (Room executes on real background threads and causes instant false timeouts). Follow `MainViewModelStateTest.kt`: use `runBlocking` + `Dispatchers.setMain(Dispatchers.Default)` + real-time `withTimeout`.

---

## 4. Release & Software Portal Publishing Workflow
- **Web / iOS PWA**: Ship shared Android features and fixes to `web/src/` in the same change. Read `web/platform.md` for browser/OS differences. Use the current Compose screen as the reference for each layout, control, gesture and theme. The browser build generates its palettes, type styles, radii and touch dimensions from the Android design system. Android and web also share the four string catalogs, version and backup contract. Verify UI changes with web/tests/theme-parity.cjs in Chromium and WebKit against native layouts. Run `node --test web/tests/*.test.mjs` and `python3 web/build.py`, then verify a desktop and iPhone-sized browser flow. Update `web/android-baseline` after porting each Android release. Vercel builds `main` in project `zero2do` for https://zero2do.vercel.app. When publishing, verify the live release before closing the task. A web-only change does not require a new APK version.
- **Default release timing**: Publish each completed and verified feature or fix in the same turn to the existing GitHub, App Labs and web channels. When all features are complete, review the consistency, convenience and efficiency of controls and entry points with the user before submitting the app to an app store.
- **App Repo**: `https://github.com/shynw1983/zero` (`gh` CLI is authenticated as `shynw1983`).
  1. Increment `versionCode` and `versionName` in `app/build.gradle.kts`.
  2. Run `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew testDebugUnitTest assembleRelease`.
  3. Copy the universal build to `/tmp/ZERO-v<VER>-release.apk`. Build again with `-PzeroArm64Only=true assembleRelease` and copy it to `/tmp/ZERO-v<VER>-arm64.apk`. Verify the package, certificate and SHA-256 of both files, push `main`, and attach both APKs to the same GitHub Release.
- **App Labs Release Portal**: `https://github.com/shynw1983/app-hub` (auto-deploys to `https://app-hub-eight-flax.vercel.app`).
  - **CRITICAL macOS Pitfall**: Do NOT run `git push`/`git fetch` inside `/Users/wushengyin/Desktop/VC/release-portal` (iCloud Desktop causes `fatal: mmap failed`). Always clone cleanly to `/tmp/app-hub-push`, update `data/apps.json` (`latestVersion`, `fileSize`, `fileName`, `downloadUrl`, `sha256`, `downloads`, `releases`), commit, push, and `rm -rf /tmp/app-hub-push`.
- **Secrets**: NEVER commit `local.properties`, an AMap Android SDK key, or any `AIzaSy…` Maps API key (verify `git diff --cached | grep -E 'AIzaSy[0-9A-Za-z_-]{30,}'` prints nothing), and never stage `.codex-attachments/` or `.kotlin/`.
