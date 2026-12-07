# ZERO on browsers and iOS

The production project is `zero2do` on Vercel. It builds the root of `shynw1983/zero` from `main` and serves the contents of `web/dist`. Open https://zero2do.vercel.app in a browser. On iOS, use Safari’s Share menu and Add to Home Screen.

## Release coupling

For every Android feature or fix, port the user-visible behavior and add a cross-platform regression where semantics can drift. The web build reads the four Android string catalogs, release version, backup schema and ATLAS mainland boundary. It also generates its palettes, type scale, hairlines, corner radii and task dimensions from ZeroColors.kt, ZeroTypography.kt and ZeroModifiers.kt. Run `node --test web/tests/*.test.mjs` and `python3 web/build.py` from the repository root. For local browser testing, serve `web/dist` over localhost. Update `web/android-baseline` after reviewing the corresponding Android release. Both Vercel’s build and Android release packaging check this version. The current Compose screens define the layout and interaction for each port. Run web/tests/theme-parity.cjs in Chromium and WebKit for all three execution themes, eight palettes, 599/600 and 839/840 breakpoints, and VAULT selection. With --screenshots DIR, the test can assemble a comparison using the local Compose render report. CI checks Android application changes for a matching web implementation, test or documented platform decision. A Git push deploys implemented code. Feature code written in Kotlin still requires a browser implementation.

## Platform behavior at Android v2.33.3

Android and Web preserve dated descendants when saving an undated project as a template. Saved views exchange completed, overdue and assigned-to-me filters in both directions. Batch edits skip read-only tasks. Moving a branch requires permission to move every task in it.

Web and iOS register the browser time zone for repeating event reminders. The private calendar feed exports planned time blocks in local wall time. Later task occurrences support removing individual reminders, files and comments.

## Platform behavior at Android v2.33.2

Android reads stored attachments in 256 KiB slices within one Room transaction. Existing files up to 3 MiB remain available in task details, copies, backups and cloud sync. Image selection samples and encodes PNG and JPEG inputs. Web and iOS continue using the same 3 MiB attachment limit and schema v10 backup format.

## Platform behavior at Android v2.33.1

Android WebDAV settings belong to each signed-in workspace or the explicitly selected guest workspace. Re-enter the destination once after upgrading from device-wide settings. Personal backup restores on both platforms retain current comments and activity on shared task branches. Web Push subscriptions belong to the account that enabled them. Sign-out clears the local binding and unsubscribes the browser. Enable notifications again for a legacy subscription or after signing in again.

## Platform behavior at Android v2.33.0

Both Android and the Web / iOS PWA now share backup schema v10 and all 12 workflow expansions: up to 5 reminders per task, multiple image/PDF/document attachments (`<= 3 MB`, up to 6 per task), reusable subtree templates with relative date offsets, multiline batch checklist entry, cross-device sync of preferences/saved filters/installment rules, local NLP quick-capture recurrence (`every day` / `每天` / `毎日` / `매일`, `every weekday`, `every N days`, `@event` / `日程:` / `予定:` / `일정:`), long-term monthly archive + deep search snippets, task assignee + "Assigned to me" view, shared comments & activity log with unread badge, Editor vs Viewer (read-only) sharing roles, and private `.ics` calendar subscription links in Account & sync. On Web / iOS 16.4+ Home Screen PWAs, users can also enable background Web Push notifications delivered via `/api/push-dispatch` when VAPID keys are configured.

## Platform behavior at Android v2.32.3

Saved events have a collapsed calendar action below notes. Android can move a personal appointment or unmodified recurring series between two writable device calendars, including separate Google accounts. The picker identifies the account and the new calendar. Guests, edited exceptions and provider-managed metadata require the calendar owner’s app. The web and iOS PWA use a collapsed single-event export in the same part of the editor.

## Platform behavior at Android v2.32.2

Open a saved ZERO event on Android, select a writable device calendar, and tap Move. The destination receives the whole event or recurring series and its reminder before ZERO retires the original. Device-owned events also offer the installed calendar editor. The browser and iOS PWA export one event from its editor as an .ics file. Import it into the destination calendar and check it before deleting the original in ZERO.

## Platform behavior at Android v2.32.1

A new numbered installment inherits active tags, priority, time estimate, first step, place trigger mode and the previous reminder setting. Its deadline can be set later. The saved rule activates on the chosen date and preserves preset lead times or a custom local clock. An existing installment opens with its own settings. Backup v9 stores pending rules and reads v1–v8 files.

## Platform behavior at Android v2.32.0

The task checklist accepts one item per pasted line. A trailing quantity such as `*2.5kg`, `＊３パック` or `×500g` becomes an editable quantity. Item and checklist menus support reordering, hiding completed items, copying the remaining items and starting a sibling task with a fresh checklist. These operations work offline with the existing Markdown backup format. On hardware keyboards, Enter adds the draft and Shift+Enter starts another line.

## Platform behavior at Android v2.31.1

Task deadline reminders include one, seven and fourteen calendar days in advance. Date-only tasks use the workspace’s all-day reminder time (09:00 by default), and timed tasks use their deadline’s local clock time. The editor shows the actual reminder date and time. The browser delivers reminders while ZERO is open in the foreground with alerts enabled.

## Platform behavior at Android v2.31.0

Task actions offer **Create next installment** for a title with digits. The preview recognizes year and installment markers across English, Chinese, Japanese and Korean. Users can select numeric fields and confirm the annual count. The browser stores the rule in the local workspace and creates an undated sibling. Opening an existing installment also works for completed tasks.

## Platform behavior at Android v2.30.3

Settings → Force update checks the deployed web build, including web-only releases. A newer build reloads in the same tab once its offline bundle is ready. If a synced workspace uses a format this client cannot read, Account & sync offers the same action. Updating keeps the signed-in session and pending edits in IndexedDB.

In VAULT’s month calendar, the week rows make room for the selected day’s agenda over 300 ms. Picking another day in the same week fades the contents in place. A tap during the transition starts from the current height. The browser follows the system’s reduced-motion preference.

## Platform behavior at Android v2.30.2

The quick-capture shortcuts share the available pane width. They measure the current language and text size, reduce spacing, then use icons for Calendar, Continuous and AI Breakdown when necessary. Today and Tomorrow retain their captions. On very narrow panes the shortcuts wrap and retain their 44px minimum targets.

## Platform behavior at Android v2.25.12

The project mark on VAULT cards uses three small circular endpoints and a fine fork within the existing 13px icon slot, matching the Android vector at 13dp.

## Platform behavior at Android v2.25.11

Task cards in VAULT lists and calendar agendas show the top-level project for a subtask, including when its ancestors have no matching date. Top-level and independent tasks show their folder when it adds context. Project and folder icons differ. Same-named projects in different folders include a folder qualifier when both appear in the current results.

## Platform behavior at Android v2.25.10

VAULT’s list menu has a persistent “Hide completed tasks” switch, enabled by default. All standard task lists share it. Explicit status filters take precedence until cleared or the user leaves the list. In project details, “Completed (N)” reveals finished descendants for the current project. Unfinished descendants remain accessible even when their parent is hidden.

## Platform behavior at Android v2.25.9

- Filters in All, Inbox and folder lists include nested tasks. An applied filter counts every matching task in the header, including completed tasks.

- Nesting a task moves its branch into the parent’s folder. Reordering siblings and promoting to the root preserve the current folder. The All list shows folder paths. Opening an older workspace fills missing subtask folders from the nearest filed ancestor once.

- The vault list, detail, nested tasks, calendar and priority board show a small people icon for tasks with an accepted collaborator. Account sync supplies the visible task IDs, including inherited access. The last successful result is available offline.

- In quick capture the title, voice and save controls occupy one bordered row. Planning shortcuts sit below it and wrap to the width of the current pane.

- In a task’s **⋯ → Share task** or **Manage sharing**, the owner sees direct access, invitations and their sources. The list appears before recipient lookup and refreshes after an invitation. An inherited row opens its source task’s sharing settings. Withdrawing an invitation or removing a member requires confirmation. Other grants continue to apply. Offline copies reflect revocation on the next successful sync.

- Both the home page and `/login/` open a standalone authentication screen when signed out. Email-code registration requires a nickname. A cached, completed account can open its own workspace offline. Sending and verifying a code or choosing a nickname requires a connection.
- Settings → Account & sync displays the signed-in nickname, email, sync, legacy device-data import and sign-out. Guest data and each signed-in workspace have separate IndexedDB keys. Personal tasks, folders, tags, places, attachments and focus history sync between the same account's devices. Open any task and choose **⋯ → Share task** to invite someone to that task and its current and future descendants. The recipient sees it as a root when its parent is private. The owner's hierarchy is preserved. The owner searches by exact nickname or email, checks the nickname and sends an in-app invitation. On the next foreground sync its recipient can open **Task invitations** above the workspace switcher or in Account & sync and choose **Accept invitation**. Older invite links can still be redeemed. Members share task content, with personal plans, reminders, tags, attachments and focus history scoped to their account. Foreground polling checks a compact revision map and fetches data when changed. The browser keeps the login session in the tab and pending account edits in IndexedDB. Service credentials and device preferences stay local.
- Each browser origin owns its IndexedDB workspaces. A full JSON backup or an explicit WebDAV push/pull transfers tasks, folders, tags, places, attachment data and focus sessions. An import previews the replacement and saves a recovery point in the same transaction. The app shell is cached after the first successful connected visit. The header offers an update when a fresh offline bundle is ready. Applying it reloads the app and keeps the IndexedDB workspace.
- The iOS home-screen app and Safari may have separate storage. Sign in to the same account to sync, or use a backup to transfer guest data. WebDAV and compatible AI endpoints must allow requests from the site origin. AI and WebDAV credentials are scoped to the tab session. Service credentials are excluded from task backups.
- NOW uses actionable leaf tasks, planned and overdue effort, temporary execution, first steps, focus sessions, and MONOLITH, RUNWAY and ATLAS views. VAULT provides planning, deadlines, recurrence, checklists, a priority board, calendar, review, nested folders and tags, batch edits, trash and restore.
- The browser checks reminders and place transitions while the app is open and foregrounded. Android’s background geofencing, launcher widgets, notification actions and device calendar integration rely on OS services. The Android task widget offers scrollable lists, a Monday-first seven-column week showing task titles, and an adaptive month grid. The Android task widget handles dates, paging, view changes, inline task previews and completion through direct launcher broadcasts. Opening full details, capture and settings uses an explicit activity. Web and iOS users can browse weeks and months in VAULT’s calendar. iOS uses the home-screen web app, its own calendar view, URL navigation and foreground alerts. The Web Share Target and speech capture entry points depend on browser support.
- ATLAS uses web map providers. Google uses an embedded map, Mapbox uses a public token, and AMap uses a separately configured Web JS key and consent. AMap coordinates are transformed for display. The stored points use WGS84. Live provider behavior depends on network access and the configured key’s origin restrictions. On Android, place search and autocomplete in calendar events and place tags use Google Places API (New) outside mainland China (falling back to Nominatim and device Geocoder if unactivated or offline) and AMap inside mainland China; on Web and iOS PWA, place search suggestions use Nominatim so no Google API keys are exposed in browser bundles.
