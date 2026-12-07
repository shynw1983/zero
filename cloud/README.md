# ZERO accounts

Android and the PWA use the project URL and publishable key in `cloud/supabase.properties`. Build environment variables with the same names override these values. Keep privileged credentials and SMTP secrets on the server.

## Supabase setup

1. Apply the files in `supabase/migrations/` in order. Migration `20261206223027_realtime_scope_membership.sql` lets authenticated devices receive personal and shared-project updates while keeping the underlying member roster private. Authenticated clients call RPCs for profile registration, exact recipient lookup, invitations and workspace sync. Tables live in the private schema.
2. In Auth enable email sign-in, new signups and email confirmation. Configure the signup confirmation and magic-link templates with `supabase/templates/magic_link.html`, six-digit codes and a ten-minute expiry. Configure custom SMTP to deliver codes to external addresses.
3. Build Android and Web with the same public configuration. New users verify their email and register a 1–32-character unique nickname. Nicknames are matched case-insensitively and exclude @ and control characters. Accounts from the original pilot keep their sync data and complete their nickname on upgrade.

## Workspace and sharing

Sign in with the same email on each device to access the private workspace. Settings → Account & sync can copy the old device data into the current account. Signing out keeps pending edits under the account that made them and returns to the login screen.

Open a task’s **⋯ → Share task**, find a registered person by their exact nickname or email, check the displayed name and send. The recipient sees the sender’s nickname in **Task invitations** and accepts in ZERO. Grants include the selected task and its current and future descendants. Personal plans, reminders, tags, locations and attachments remain account-specific.

Open **⋯ → Manage sharing** to see the owner, members, pending invitations and inherited access. Owners can invite or switch collaborators between **Editor** and **Viewer** (read-only) roles at the source task, withdraw invitations or remove memberships. Old invitation tokens cannot restore a removed grant. A separate invitation to another branch still applies.

## v2.33.0 Server Endpoints (Web Push & Private .ics Feed)

1. The delivery safeguards are in `supabase/migrations/20261206203254_workspace_backup_and_delivery_guards.sql`. The v2.33.0 migration is `20261206000100_v233_all_features.sql`. This adds `role` support to sharing, `assigneeId`/`assigneeName`/`extraReminders`/`taskComments`/`taskFiles`/`taskTemplates`/`syncedPreferences` sync support, `zero_register_push` / `zero_unregister_push`, `zero_calendar_feed`, and `service_role` RPCs (`zero_internal_calendar_feed`, `zero_internal_due_pushes`, `zero_internal_mark_pushes`, `zero_internal_prune_pushes`).
2. Configure the following Environment Variables in the Vercel project (`zero2do`):
   - `SUPABASE_URL` & `SUPABASE_SERVICE_ROLE_KEY` (used only inside serverless `/api/*.mjs` functions)
   - `VAPID_PUBLIC_KEY` (passed cleanly to `web/build.py` for PWA subscription), `VAPID_PRIVATE_KEY`, and `VAPID_SUBJECT` (e.g., `mailto:support@zero2do.app`)
   - `CRON_SECRET` (Bearer secret required by `/api/push-dispatch`)
3. Point a 1–5 minute external cron ping (e.g., cron-job.org or GitHub Actions schedule) to `GET https://zero2do.vercel.app/api/push-dispatch` with header `Authorization: Bearer <CRON_SECRET>` to deliver background Web Push notifications to Chrome/Safari/iOS Home Screen PWAs.
4. Users can copy or rotate their private `.ics` subscription URL (`https://zero2do.vercel.app/api/calendar-feed?token=<64-hex>`) in **Settings → Account & sync** on both Android and Web/iOS.

Migration `20261207002717_push_reminder_delivery.sql` adds device time zones and per-device delivery state. Each dispatch catches up the previous 60 minutes. Daily, weekly, monthly and yearly events follow the subscribing device’s local calendar. An existing bound subscription starts with UTC and refreshes its zone when the updated app next opens online.

The service role calls `zero_internal_claim_pushes` for up to 16 reminders at a time. `zero_internal_finish_pushes` records successes and removes expired subscriptions. A transient failure becomes eligible again after a two-minute lease while the reminder is inside the catch-up window. If sending succeeds but the acknowledgement is lost, a retry can reach the push provider again with the same notification tag.

## Verification

The v2.33.1 browser calls `zero_register_bound_push` when the user enables push. The dispatcher selects only those account-bound subscriptions. Older registrations must be renewed in the upgraded app.

Run the SQL regressions in `supabase/tests/` on a disposable migrated database. Each script rolls back its fixtures. For real OTP and sync integration, use a local Supabase API on port 54321 with Mailpit on port 54324 and set `ZERO_LOCAL_TEST_PUBLISHABLE_KEY`. Configure a one-second resend interval, both OTP templates, and sufficient local email quota. Run `node supabase/tests/local-pilot.mjs` for two new registrations, second-device sync and shared-task refresh in both directions after PostgreSQL confirms the Realtime subscriptions. Android’s `LocalSupabaseAccountTest` exercises existing confirmed local fixtures `native-a@zero.example.test` and `native-b@zero.example.test`.
