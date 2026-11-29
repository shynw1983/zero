# ZERO five-person pilot

Android and the PWA read the same public project URL and publishable key from
`cloud/supabase.properties`. Build environment variables with the same names
override the file. Only the hosted project URL and the `sb_publishable_` key
belong in client builds.

## Enable the pilot

1. Apply `supabase/migrations/202611290001_zero_accounts.sql` to the selected
   Supabase project. The application tables live in `zero_private`. Only the
   three authenticated RPCs are exposed through the Data API.
2. In Auth, enable email login. Use `supabase/templates/magic_link.html` for the magic-link email template, configure six digits, a ten-minute expiry and custom SMTP for
   delivery to external testers. These Auth settings apply to the whole
   Supabase project. Check existing applications before changing them.
3. Provision each tester as a confirmed Auth user and place their lowercase
   email in a distinct seat (1–5) in `zero_private.testers`. For example,
   use a parameterized insert into `zero_private.testers(seat,email)`.
   The clients request OTPs with `create_user=false`. Removing a seat
   prevents further reads or writes through the pilot APIs.
4. Build the PWA and the APK against the same project. In Settings → Account &
   sync, sign in on each device. To bring a pre-login workspace into the
   account, select Copy device data into account. Signing out returns to the
   device workspace. Unsynced account changes resume on the next sign-in.

## Two-account acceptance

Create a private task and a top-level project as A. Sign in as A on a second
device and check both. Open the project task’s detail and choose **⋯ → Share task**. Enter B’s email, generate the invitation link and send it to B.
The URL fragment can be opened in the PWA or pasted into Android. Change the
project title or a child task as B and sync. A sees the change. B cannot see
A's private task, reminders, locations, tags or attachments. Log out and
verify the guest workspace is restored.

Run `supabase/tests/zero_accounts.sql` against a disposable Supabase database.
It creates temporary identities in a transaction and rolls the transaction back.
The client tests are `node --test web/tests/*.test.mjs` and Android's
`testDebugUnitTest`.

For the end-to-end login tests, use a local Supabase API on port 54321 and
Mailpit on port 54324. Apply the migration, use the six-digit email template
and set the local Auth email resend interval to one second so the tests can
sign in on a second device. Give four confirmed test addresses a seat each
using the provisioning step above.

- `node supabase/tests/local-pilot.mjs` uses `alice@zero.example.test` and
  `bob@zero.example.test` for three OTP logins.
- Android's `LocalSupabaseAccountTest` uses `native-a@zero.example.test` and
  `native-b@zero.example.test` to exchange tasks using Room.

Both tests read the local public key from `ZERO_LOCAL_TEST_PUBLISHABLE_KEY`.
