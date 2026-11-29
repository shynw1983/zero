# ZERO on browsers and iOS

The production project is `zero2do` on Vercel. It builds the root of `shynw1983/zero` from `main` and serves the contents of `web/dist`. Open https://zero2do.vercel.app in a browser. On iOS, use Safari’s Share menu and Add to Home Screen.

## Release coupling

For every Android feature or fix, port the user-visible behavior and add a cross-platform regression where semantics can drift. The web build reads the four Android string catalogs, release version, backup schema and ATLAS mainland boundary. Run `node --test web/tests/*.test.mjs` and `python3 web/build.py` from the repository root. For local browser testing, serve `web/dist` over localhost. Update `web/android-baseline` after reviewing the corresponding Android release. Both Vercel’s build and Android release packaging check this version. CI checks Android application changes for a matching web implementation, test or documented platform decision. A Git push deploys implemented code. Feature code written in Kotlin still requires a browser implementation.

## Platform behavior at Android v2.23.1

- Each browser origin owns an IndexedDB workspace. A full JSON backup or an explicit WebDAV push/pull transfers tasks, folders, tags, places, attachment data and focus sessions. An import previews the replacement and saves a recovery point in the same transaction. The app shell is cached after the first successful connected visit. The header offers an update when a fresh offline bundle is ready. Applying it reloads the app and keeps the IndexedDB workspace.
- The iOS home-screen app and Safari may have separate storage. Use a backup to transfer existing data. WebDAV and compatible AI endpoints must allow requests from the site origin. AI and WebDAV credentials are scoped to the tab session. Service credentials are excluded from task backups.
- NOW uses actionable leaf tasks, planned and overdue effort, temporary execution, first steps, focus sessions, and MONOLITH, RUNWAY and ATLAS views. VAULT provides planning, deadlines, recurrence, checklists, a priority board, calendar, review, nested folders and tags, batch edits, trash and restore.
- The browser checks reminders and place transitions while the app is open and foregrounded. Android’s background geofencing, launcher widgets, notification actions and device calendar integration rely on OS services. iOS uses the home-screen web app, its own calendar view, URL navigation and foreground alerts. The Web Share Target and speech capture entry points depend on browser support.
- ATLAS uses web map providers. Google uses an embedded map, Mapbox uses a public token, and AMap uses a separately configured Web JS key and consent. AMap coordinates are transformed for display. The stored points use WGS84. Live provider behavior depends on network access and the configured key’s origin restrictions.
