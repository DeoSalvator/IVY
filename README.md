# IVY

IVY watches incoming SMS on a phone that's normally kept silent or on
vibrate, and when a message looks like actionable work — a shift offer, a
booking inquiry, a call-time change, a cancellation, a coverage request — it
breaks through with a loud spoken alert: **"WORK. WORK. [short details]."**
Every other text behaves exactly as it always has.

## Status of this build

This repository is a **complete, real Android Studio project** — every
Kotlin source file, the Gradle build, the manifest, Compose UI, Room schema,
tests, and resources are fully written out, not stubs or pseudocode.

It was **not compiled into an APK in the environment that generated it**,
because that sandbox's network access does not reach Google's Maven
repository or the Gradle distribution server, both required to resolve the
Android Gradle Plugin, AndroidX, and Compose dependencies. The pure
classification logic (the part with no Android dependency) was extracted and
compiled/tested standalone against a real Kotlin compiler and JUnit in that
same sandbox — **all 29 unit tests pass** (see `app/src/test/`). Everything
else has been written to compile cleanly against current stable versions but
has not been verified by Gradle itself.

**To get `IVY-debug.apk`:** open this folder in Android Studio (Ladybug or
newer) with network access, let Gradle sync, then Build > Build Bundle(s) /
APK(s) > Build APK(s) — or from a terminal with the SDK installed:
`./gradlew assembleDebug`. There is nothing else to configure for a debug
build.

## What IVY does

- Reads incoming SMS on-device and classifies whether it's actionable work.
- On a HIGH-confidence match: full-screen alert (works over the lock
  screen), repeating vibration + spoken "WORK. WORK. ..." summary, and a
  persistent notification with OPEN MESSAGE / ACKNOWLEDGE actions.
- On a MEDIUM-confidence match: configurable — quiet notification, a single
  soft spoken line, or the full alert, per your settings.
- Everything else: completely normal, silent SMS. IVY does nothing.
- A master WORK ALERTS switch turns the whole thing off without touching
  your regular messaging app.
- TEST WORK ALERT on the main screen simulates a real alert end to end so
  you can check volume, speech, vibration, lock-screen behavior, and DND
  behavior without waiting for a real message.

## Classification method

V1 ships a **rule-based, weighted-signal classifier**
(`RuleBasedWorkClassifier`), not a language model. It scores structural and
pragmatic signals — is this a request, does it reference availability, a
schedule change, a cancellation, coverage, a booking, a rate, a date, a
time, a location — rather than matching a fixed keyword list like "work" or
"shift". Short, ambiguous follow-ups ("Can you do tomorrow?") pull in a
handful of recent messages from the same thread to disambiguate.

This is intentionally not the final word: the entire pipeline depends only
on the `WorkClassifier` interface
(`app/src/main/java/com/salva/ivy/classifier/WorkClassifier.kt`), so a
stronger on-device engine — an ML Kit GenAI on-device model, or a bundled
TFLite classifier trained on the feedback IVY collects locally — can replace
`RuleBasedWorkClassifier` with no changes anywhere else.

Confidence tiers (configurable in Settings):
- **HIGH** (≥ 65% by default) → full alert
- **MEDIUM** (35–65% by default) → your chosen medium-confidence behavior
- **LOW** (< 35%) → normal SMS, IVY does nothing

## Privacy model

- Classification runs entirely on-device. Nothing is uploaded anywhere by
  default, and there is no server component in this project.
- IVY reads recent messages **from the same conversation** (a handful, on
  demand) only when a new message is short/ambiguous enough to need
  disambiguating context. It does not scan or retain your full SMS history.
- The local database stores only the **derived, already-short spoken
  summary** and structured fields (sender, date/time/location text, type,
  confidence) for each alert — not the raw SMS body.
- Feedback ("WORK ✓" / "NOT WORK") is stored locally only and never
  transmitted.
- `allowBackup` is disabled and explicit data-extraction rules exclude the
  database and preferences from any future cloud backup or device transfer
  path, as defense in depth.
- Full details: see `PRIVACY.md`.

## Permissions and why

| Permission | Why |
|---|---|
| `RECEIVE_SMS`, `READ_SMS` | See incoming texts to classify them; read a few recent same-thread messages for context |
| `POST_NOTIFICATIONS` | Show the work alert notification (Android 13+) |
| `VIBRATE` | Alert vibration pattern |
| `USE_FULL_SCREEN_INTENT` | Surface the WORK screen over the lock screen for HIGH-confidence alerts |
| `ACCESS_NOTIFICATION_POLICY` | Let a HIGH-confidence alert ring/speak through Do Not Disturb, only if you grant this in system settings |
| `RECEIVE_BOOT_COMPLETED` | Recreate notification channels after reboot |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | Keep an active alert's audio/TTS running reliably while it repeats, until acknowledged |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Reduce the chance a work alert is delayed or dropped by aggressive battery management |

Every one of these is explained to the user in onboarding before being
requested; none is requested silently.

## Behavior when the phone is silent / in Do Not Disturb

- **Silent/vibrate, no DND:** the work notification channel is
  `IMPORTANCE_HIGH` with its own alarm-usage sound and vibration pattern, so
  it plays regardless of the phone's ringer state — this is standard
  Android notification-channel behavior and needs no special permission.
- **Do Not Disturb:** the same channel calls `setBypassDnd(true)`, but this
  only takes effect if the user has separately granted **Notification
  Policy Access** in Android Settings (requested, with explanation, during
  onboarding step 4). Without that grant, DND suppresses the alert like any
  other app — IVY cannot and does not bypass DND without explicit user
  consent, since Android does not allow that.
- The full-screen intent additionally uses `showWhenLocked` +
  `turnScreenOn` so a HIGH-confidence alert can appear over a locked screen.

## Android version support

- `minSdk 26` (Android 8.0) — required for notification channels.
- `targetSdk 35`.
- `POST_NOTIFICATIONS` is requested at runtime only on API 33+, per platform
  requirements; below that it's implicitly granted.

## SMS ingestion: what works where

- **Directly installed APK (sideloaded or via Android Studio):** IVY
  receives `SMS_RECEIVED` broadcasts as a manifest-registered, non-default
  SMS app, as long as the user has granted `RECEIVE_SMS`/`READ_SMS`. This is
  the primary supported path for this project.
- **Google Play distribution:** apps that are not the user's default SMS
  handler are restricted by Play policy from declaring SMS/Call Log
  permissions except for a narrow set of approved core use cases (e.g.
  being a default SMS/dialer replacement, or specific verified exceptions).
  A shift-alert utility like IVY would very likely **not** qualify for
  `RECEIVE_SMS`/`READ_SMS` under Play's current SMS/Call Log policy without
  becoming the default SMS app or securing a policy exception — this is a
  real constraint of the Play Store, not an IVY limitation, and it should be
  reviewed against Google's current policy before any Play submission.
- **Becoming the default SMS app:** would lift the Play restriction above
  but is a much bigger commitment (IVY would need to implement full SMS
  storage/sending per Android's default-app contract) and is deliberately
  out of scope for V1, per the product spec ("IVY should NOT become the
  default SMS application unless that is genuinely required").
- **Practical implication:** as built, IVY is intended for direct
  installation (sideload / Android Studio / internal distribution), not a
  public Play Store listing, unless you pursue one of the paths above.

## Project structure

```
app/src/main/java/com/salva/ivy/
  classifier/   WorkClassifier interface, WorkClassification model, RuleBasedWorkClassifier
  sms/          SmsPipeline (orchestrator), ConversationContextProvider
  receiver/     SmsReceiver, BootReceiver
  alert/        NotificationChannels, TextToSpeechEngine, AlertDispatcher, WorkAlertService
  data/db/      Room entities, DAOs, AppDatabase
  data/settings/SettingsRepository (DataStore)
  ui/           MainActivity (nav host), WorkAlertActivity (lock-screen alert)
  ui/main/      Main status screen + ViewModel
  ui/settings/  Settings screen + ViewModel
  ui/onboarding/Onboarding sequence
  ui/history/   Alert history list
  util/         DedupeKey, PhoneNumberNormalizer, PermissionStatus
app/src/test/   Unit tests: classifier corpus (29 cases), dedupe-key tests
```

## Build

Requires Android Studio (Ladybug/2024.2+) or a standalone Android SDK +
JDK 17, with normal internet access to Google's Maven repo.

```
./gradlew assembleDebug     # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew test              # unit tests
./gradlew lint               # static analysis
```

## Install the APK

```
adb install app/build/outputs/apk/debug/app-debug.apk
```
or copy the APK to the device and open it (allow install from this source
if prompted).

## Run tests

```
./gradlew test          # JVM unit tests (classifier, dedupe key)
./gradlew connectedCheck # instrumented tests, requires a device/emulator
```

## Creating a signed release

No keystore is checked into this repository. To produce
`IVY-release.apk`:

1. Generate a keystore if you don't have one:
   `keytool -genkey -v -keystore ivy-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias ivy`
2. Set these environment variables before building:
   `IVY_KEYSTORE_PATH`, `IVY_KEYSTORE_PASSWORD`, `IVY_KEY_ALIAS`, `IVY_KEY_PASSWORD`
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`

Without those environment variables, `assembleRelease` still builds (the
`release` build type is otherwise fully configured — minified, shrunk), but
the output APK will be unsigned and cannot be installed as-is.

## Known limitations

- **The classifier is a heuristic scorer, not an LLM.** It's tuned against a
  synthetic corpus (see below) and will have real false positives/negatives
  on phrasing outside that corpus. It's designed to be swapped later — see
  "Classification method" above.
- **Not verified against Gradle/AGP in this delivery** — see "Status of this
  build" above. The pure classification logic was compiled and unit-tested
  directly; the Android-specific code (UI, services, receivers) has not been
  through an actual Android build in this environment.
- **Google Play distribution is constrained** by SMS permission policy —
  see "SMS ingestion" above.
- **Contact-name resolution isn't wired up.** `senderDisplayName` is stored
  but nothing currently looks it up from the Contacts provider — alerts show
  the raw phone number until that's added (would need `READ_CONTACTS`,
  deliberately not requested in this V1 since it's not yet used).
- **Sender learning UI is data-layer only.** `SenderDao`/`SenderClassification`
  fully model "Work source / Normal / Never trigger", and feedback
  auto-adjusts a sender after a NOT WORK correction, but there's no
  dedicated screen yet to browse/edit sender classifications directly —
  today that only happens implicitly via feedback.
- **Multi-SIM / RCS:** only classic SMS via `Telephony.Sms` is handled;
  RCS messages that don't fall back to SMS are out of scope.
- **Foreground service type `mediaPlayback`** was chosen as the closest fit
  for a TTS/alarm-audio foreground service under Android 14's foreground
  service type restrictions; revisit if Play policy flags it — a dedicated
  type may fit better depending on final policy interpretation at submission
  time.

## Testing

`app/src/test/java/com/salva/ivy/classifier/RuleBasedWorkClassifierTest.kt`
contains a synthetic corpus covering every category from the spec: AV shift
offers, call-time changes, cancellations, coverage requests, guitar
bookings, private event/venue/session inquiries, rate requests, an
ambiguous message resolved via thread context, payment notifications,
work-related thank-yous, spam, marketing, personal conversation, an OTP, a
delivery notification, a wrong number, and a known work-sender sending a
non-work message. All 29 tests (this file + `DedupeKeyTest.kt`) pass.
