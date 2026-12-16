# MedReminder

A medication management and family reminder app for Android 10+ (API 29+), built with Kotlin,
Jetpack Compose, Material 3, Room, Hilt, WorkManager and AlarmManager, with optional Firebase
cloud sync.

- Everything works offline in guest mode with no account.
- Reminders are delivered from on-device alarms with Taken and Snooze actions right in the notification.
- Stock goes down only when a dose is marked Taken. Refill dates are estimates, and the app always shows them as estimates.
- As-needed (PRN) medicines are logged when taken, checked against the user's own gap and 24-hour limits.
- Health logs (blood pressure, blood sugar, weight) with trend charts, and a mood and symptom diary.
- Doctor appointments with a reminder before each visit, and a PDF doctor report.
- Adherence percentage plus streaks (days in a row with every dose taken).
- Family profiles, caregiver invitations (only after explicit consent), adherence history and export.
- Wear OS app (`:wear`): today's doses on the watch, with Taken, Snooze and Skip sent back to the
  phone over the Wear OS Data Layer and recorded there like any other tap (stock, history, alarms).
  Phone reminder notifications also show on the watch with their actions, as Android does by default.
- The app gives no medical advice and has no AI features. There is no drug interaction checker, on purpose:
  that would be medical advice, and there is no free, licensed interaction dataset to build it on
  (NLM retired the RxNav interaction API on 2 January 2024; DrugBank's interaction data needs a
  commercial licence). Health readings are recorded, never judged as high or low.

## Project layout

Single `:app` module with feature packages:

```
app/src/main/java/com/gopinath/medreminder/
  core/designsystem   Theme (brand palette, light/dark), components, inputs, photo store
  core/util           TimeProvider (injectable clock), formatters, SQLCipher key provider
  data/db             Room entities, DAOs, relations, converters, migrations (schema exported to app/schemas)
  data/prefs          DataStore settings
  data/repo           Repositories, user session, sample data, exporter (JSON, CSV, PDF doctor report)
  domain              Pure Kotlin: ScheduleGenerator, validators, adherence/refill calculators,
                      streaks, as-needed limits, doctor report content, family permissions,
                      plan limits, sync conflict resolver
  reminder            ReminderEngine (reconciler), AlarmScheduler, DoseNotifier, DoseActions,
                      receivers (alarm, notification actions, boot/time/zone), workers, diagnostics
  sync                Firebase gateway, auth, Firestore sync + invitations, FCM, analytics
  billing             Play Billing subscription
  navigation / ui     Navigation graph and all screens (one package per feature)
wear/                 Wear OS app (Compose for Wear OS): today's doses, Taken / Snooze / Skip
wearprotocol/         What the phone and the watch send each other (shared by :app and :wear)
firebase/             firestore.rules, indexes, Cloud Function for family-activity pushes
```

## How the reminder engine works

1. **One row per dose.** `ScheduleGenerator` expands every schedule type (1–4 times a day, custom
   times, every X hours, specific weekdays, every X days, one-time) into individual occurrences.
   Each dose has a stable id, `"<scheduleId>@<local date-time>"`, and inserts use `IGNORE`, so
   running the generator again never creates duplicates.
2. **Reconcile, don't patch.** `ReminderEngine.reconcile()` is idempotent. It generates doses 14
   days ahead, re-times pending doses after a time-zone change (wall-clock time stays the same),
   deletes obsolete future doses after an edit, pause, stop or delete (past history is kept),
   marks overdue doses as missed, and sets alarms for the next 48 hours. It runs after every edit,
   on app start and resume, on boot, after app updates, on time and time-zone changes, when the
   exact-alarm permission changes, and every 15 minutes from WorkManager.
3. **Alarms.** There is one `PendingIntent` per dose, identified by a unique data URI, so
   scheduling a dose again replaces its alarm. The engine uses `setExactAndAllowWhileIdle` when
   exact alarms are allowed and falls back to `setAndAllowWhileIdle` (which can be several minutes
   late) when they aren't. The Reminder diagnostics screen explains each permission that's off.
4. **No duplicate notifications.** `notifiedAt` on each dose means a restored alarm or a lost
   alarm noticed later is shown at most once. A lost alarm is flagged as "late".
5. **Actions.** `DoseActions` changes a dose's status inside a database transaction and writes
   an audit row. Tapping Taken twice changes nothing the second time. Snooze sets a temporary
   alarm and leaves the schedule and `scheduledAt` unchanged. A correction from history restores
   or deducts stock as needed and keeps the earlier value in the audit trail.

6. **Ring like an alarm (optional).** With Settings → Reminders → *Ring like an alarm* on, a due dose
   starts `AlarmRingService`, a short foreground service that loops the alarm tone with vibration and
   opens `AlarmActivity` over the lock screen (big Taken, Snooze and Stop ringing buttons, the pill
   photo). It stops after two minutes and leaves the normal notification behind. Medicine names stay
   hidden on the lock screen until the phone is unlocked if *Hide medicine names* is on. Android 14+
   asks the user to allow full-screen alarms; Reminder diagnostics shows when it is off. Backlog
   (late) reminders never ring.
7. **Family voice reminders.** Each medicine can have a voice clip of up to 20 seconds recorded on the
   Add / Edit medicine screen (for example "Amma, BP mathirai saapidunga"). It plays in place of the
   usual sound: looped in alarm style, or twice otherwise. Clips live in app-private storage
   (`files/voice/<medicineId>.m4a`), are never synced, and the microphone is asked for only when the
   user taps Record.
8. **Around-meals schedules.** A schedule can be "Around meals" (before / with / after breakfast, lunch
   and dinner) instead of clock times. The meal anchors are stored as tokens in `reminderTimes`
   (`AFTER_BREAKFAST`), so the schema is unchanged, and the times come from the household's meal
   times in Settings (default 8:00, 13:00, 20:00, 30 minutes before or after). When a meal is logged
   from the Home screen, `MealLogger` moves today's "with" and "after" doses for that meal to follow
   it, the same way a snooze does: the dose keeps its scheduled time and the change is audited.

9. **As-needed (PRN) medicines.** Turning on *Take as needed* on the Add / Edit medicine screen saves the
   medicine with no schedule (any earlier schedule is switched off), so it never gets reminders or
   generated doses. Optional limits come from the prescription or pack label: hours between doses and
   the most in any 24 hours (a rolling window). Home and the medicine screen show when it was last taken
   and when the next dose is within the limits. *Log a dose now* writes a Taken dose row
   (`scheduleId = "prn"`, id `prn:<medicineId>@<local date-time>`) in one transaction with the stock
   deduction and an audit row. Logging outside the limits asks first and is recorded honestly if the
   user goes ahead. As-needed doses are left out of adherence, the day overview and streaks.
10. **Appointment reminders.** Appointments use the same `AlarmScheduler` with `AlarmKind.APPOINTMENT`.
   `reconcile()` arms reminders due in the next 48 hours, and shows a reminder at once if its time
   passed while the phone was off (before the visit only). `notifiedAt` makes each reminder show once;
   editing the time or reminder resets it. They use the "Doctor appointments" notification channel.
11. **Wear OS.** The `:wear` app lists today's doses (published by `WearBridge` as a Data Layer item) and sends
   Taken / Snooze / Skip back as messages that `WearActionService` records through `DoseActions`. Dose notifications also carry a `WearableExtender` with Taken and
   Snooze 10 min, which run in the background (no phone screen opens) and share a dismissal id, so the
   bridged watch copy works on its own and clears on both devices. Alarm-style ringing is an ongoing
   foreground notification, which Wear OS doesn't normally bridge, so with *Ring like an alarm* on, the watch
   may only see the notification left behind after ringing stops; the watch app still shows the dose. Not yet tried on a real watch.

MedReminder can't guarantee delivery when notifications, exact alarms or background activity are
turned off. It says this in the app and doesn't claim otherwise.

## Building

Requirements: Android Studio (Ladybug or newer, with its bundled JDK), Android SDK 37 platform, build-tools 36+.

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:assembleDebug        # debug APK with sample data and a Premium debug toggle
./gradlew :app:testDebugUnitTest    # unit + Robolectric + Compose UI tests
./gradlew :app:bundleRelease        # release AAB (R8-minified)
```

`settings.gradle.kts` resolves Maven Central through Google's mirror
(`maven-central.storage-download.googleapis.com`), because `repo.maven.apache.org` is blocked on
some networks. The Robolectric tests use the same mirror.

Debug builds seed realistic sample data the first time they run (you plus two parents, six
medicines, a week of history) and turn on the Premium debug override so every feature can be
tried. Release builds start empty with only your own profile.

## Configuration (secrets stay out of the repo)

Put these in `~/.gradle/gradle.properties`:

```properties
# Release signing (required for Play)
release.storeFile=/absolute/path/upload-keystore.jks
release.storePassword=...
release.keyAlias=upload
release.keyPassword=...

# Google sign-in: the OAuth *web* client id from Firebase console → Authentication → Google
medreminder.googleWebClientId=1234-abc.apps.googleusercontent.com

medreminder.supportEmail=support@yourdomain.com
```

Create the upload keystore yourself, for example with Android Studio → Build → Generate Signed
Bundle, or with `keytool -genkeypair -v -keystore upload-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload`.

### Firebase (optional, needed for accounts, cloud backup and family sharing)

1. Create a Firebase project and add an Android app with package `com.gopinath.medreminder`
   (add `com.gopinath.medreminder.debug` too for debug builds).
2. Download `google-services.json` into `app/`. It is git-ignored. When the file is present, the
   build applies the Google Services and Crashlytics plugins automatically. Without it, the app
   runs fully on the device and the cloud options say they aren't set up.
3. Turn on Authentication (Email/Password and Google), Firestore, Cloud Messaging, Crashlytics and
   Remote Config.
4. Deploy the rules and the function from `firebase/`:
   ```bash
   cd firebase && firebase deploy --only firestore:rules,firestore:indexes,functions
   ```
5. Remote Config keys (optional): `paywall_headline` (string) and `paywall_hidden_base_plans`
   (comma-separated base plan ids to hide).

### Google Play Billing

Create a subscription with product id `medreminder_premium` and monthly and yearly base plans.
Prices come from Play Console, so you can change them without an app update. Offer tags show as
badges on the paywall.

## Health records and the doctor report

- **Health logs** (Profile → Health records, or Home → Quick actions): blood pressure (top, bottom,
  optional pulse), blood sugar in mg/dL (fasting, after food or random) and weight in kg, per profile,
  with a line chart of the last 30 readings. Input checks catch typing mistakes only (for example a
  bottom number higher than the top one); readings are never labelled as good or bad.
- **Mood and symptoms**: a 5-step mood, common symptoms or your own, and a note.
- **Appointments**: doctor or clinic, reason, place, date and time, and a reminder (none, 30 min,
  1 h, 2 h or 1 day before). Mark as done or cancel; cancelling turns the reminder off.
- **Doctor report (PDF)**: from Dose history, for the selected profile (or everyone) and date range.
  It's drawn on A4 pages with Android's `PdfDocument` and covers adherence (overall, per medicine and
  the streak), current medicines with their schedules, as-needed use, each health log with a short
  summary (count and average, or first and latest weight), the diary and upcoming appointments. The
  content is built by the pure `DoctorReportBuilder`, so it's unit tested without drawing a PDF. It's
  saved through the system file picker, like the CSV export.

Health logs, the diary and appointments are kept on the device only. They aren't synced to the cloud
or shared with caregivers; they leave the phone only in an export the user makes. The full JSON
export includes them.

## Database migrations

The schema is at version 2 (`app/schemas/.../2.json`). `MedDatabase.MIGRATION_1_2` adds
`asNeeded`, `prnMinGapMinutes` and `prnMaxPer24h` to `medicines` (existing medicines stay scheduled)
and creates `health_logs`, `diary_entries` and `appointments` with their indices. It only adds, so all
existing data is kept. `MigrationTest` builds a real version-1 database from `1.json`, fills it, opens
it with the current Room database and checks that Room's schema validation passes and the data is
still there.

## Free vs Premium

| | Free | Premium |
|---|---|---|
| Active medicines | 5 | Unlimited |
| Profiles | You only | Up to 10 family profiles |
| Dose history shown | Last 30 days (older data is kept) | Unlimited |
| Refill alerts | Default threshold | Per-medicine thresholds and reminder dates |
| Health logs, diary, appointments, streaks, as-needed medicines | ✓ | ✓ |
| CSV history export and PDF doctor report | — | ✓ |
| Cloud backup, sync, caregivers | — | ✓ |

Full JSON data export and account deletion are free for everyone. The app shows no ads on any
plan, and the advertising-ID permission is removed from the manifest.

## Privacy and security

- The Room database is encrypted with SQLCipher. Its random key is wrapped by an AES-GCM key in
  the Android Keystore.
- Android cloud backup and device transfer are turned off for all app data
  (`data_extraction_rules.xml`). Use the in-app, account-scoped sync instead.
- Medicine names are hidden on the lock screen by default (a public notification version is used).
- Usage analytics are opt-in and never include medicine, dose or family details. Crash reporting
  can be turned off.
- Firestore rules: profile owners have full access. Caregivers get read access and can record
  dose outcomes only, after accepting an invitation addressed to their email. Viewers see the
  profile summary only. Everything else is denied.
- Photos stay on the device and are never synced.

## Tests

`./gradlew :app:testDebugUnitTest` runs 59 JVM tests:

- `ScheduleGeneratorTest`: every schedule type, multiple daily reminders, end dates, time-zone behaviour, daily consumption
- `DomainRulesTest`: adherence (excludes future, pending and cancelled doses), missed counts, refill maths, stock status, family permissions, plan limits, offline-sync conflict resolution, schedule validation
- `ReminderEngineTest` (Robolectric + in-memory Room): dose generation, idempotency, obsolete-alarm cancellation on edit and pause, missed detection, snooze vs missed, time-zone re-timing, reboot restoration, lost-alarm late notification, duplicate-alarm suppression, exact-alarm fallback
- `DoseActionsTest`: stock deducted once, no deduction for skipped or missed doses, snooze keeps the schedule, correction restores stock and writes the audit trail, insufficient stock, caregiver attribution
- `UiFlowTest` (Compose + Robolectric): onboarding flow, and the Add Medicine validation and save flow
- `NewFeaturesTest`: as-needed gap and rolling 24-hour limits, adherence and overview ignoring as-needed doses, streaks (missed and skipped end them, empty days and today in progress don't), health input checks, as-needed schedule text, doctor report content
- `AsNeededAndAppointmentsTest` (Robolectric + in-memory Room): as-needed medicines get no doses or alarms, logging a dose deducts stock once and a correction restores it, appointment reminders are armed, shown once, re-armed on edit, shown late after a lost alarm, and never for cancelled or past visits
- `MigrationTest` (Robolectric): a real version-1 database migrates to version 2 with its data intact

Notification delivery, Doze behaviour and manufacturer battery limits need testing on real
devices. The Reminder diagnostics screen lists what to check.
