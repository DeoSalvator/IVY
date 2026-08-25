# IVY privacy model

## What IVY reads

- Incoming SMS content, via `RECEIVE_SMS`, to classify whether a message is
  actionable work.
- A small, bounded number of recent messages (default: 4) from the **same
  conversation thread**, via `READ_SMS`, but only when the new message is
  short enough to be ambiguous on its own (roughly 8 words or fewer). This
  is a targeted, on-demand read — not a background scan or ongoing sync of
  your message history.

## What IVY does NOT do

- IVY does not upload SMS content anywhere. There is no server component in
  this project; classification runs entirely on-device.
- IVY does not scan your full SMS history. It only reads recent-thread
  context for a specific incoming message, at the moment that message is
  being classified.
- IVY does not log complete SMS bodies. Debug logs reference senders only by
  the last 4 digits of their number and log classification outcomes (tier,
  work/not-work), never the message text.
- IVY does not request `READ_CONTACTS` in this version, so it cannot and
  does not read your contact list.

## What is stored locally, and where

Local storage uses two mechanisms, both on-device only:

**Room database (`ivy.db`)**
- `work_alerts`: one row per alert IVY has raised. Stores the sender
  address, a **derived short spoken summary** (e.g. "Shift available today
  at 3 PM. Test Venue."), extracted date/time/location strings, the message
  type/urgency/confidence, and acknowledgement state. It does **not** store
  the original SMS body.
- `senders`: per-sender classification (work source / normal / never
  trigger) and message counts, used to inform (never solely decide)
  classification confidence.
- `feedback`: your WORK ✓ / NOT WORK corrections on past alerts, with a
  timestamp, for local reference and any future personalization work.

**DataStore preferences (`ivy_settings`)**
- Your settings: alert toggles, thresholds, volume, repeat behavior,
  onboarding completion. No message content.

## Backups and transfer

`android:allowBackup="false"` is set at the application level, so by default
none of this data is included in Android's automatic cloud backup or device
transfer. `data_extraction_rules.xml` additionally and explicitly excludes
the database and preferences from both `cloud-backup` and `device-transfer`
domains, as defense in depth in case backup is ever re-enabled in a future
version.

## Feedback and future personalization

The spec explicitly calls for architecting feedback so it *could* later
improve personalized classification, without silently retraining anything
unpredictable in V1. Accordingly:

- Feedback is stored locally only, never transmitted.
- The only behavior feedback currently drives automatically is: a "NOT WORK"
  correction on a message from a sender with unknown classification nudges
  that sender toward "Normal" — a narrow, explainable, locally-computed
  effect, not model retraining.
- Any future on-device model swap (see README "Classification method")
  that wanted to use this feedback corpus would still run entirely
  on-device behind the same `WorkClassifier` interface.

## Third-party data sharing

None. IVY has no analytics SDK, no crash-reporting SDK, and no network
calls to any third party in this version.
