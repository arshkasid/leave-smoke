# Leave Smoke

An Android app that helps people quit smoking and stay quit. Private by default: everything is stored
encrypted on the phone, and the AI coach runs on the device.

**Download:** [`releases/leave-smoke-v1.0.0.apk`](releases/leave-smoke-v1.0.0.apk) (Android 8.0+, arm64 / x86_64).
Enable "Install unknown apps" for your browser or file manager, then open the APK.

## Features

| Area | What it does |
|---|---|
| Onboarding | Quit date, habits, price per pack, currency, your reason, quit method, country |
| Dashboard | Live smoke-free timer, money saved, cigarettes avoided, life regained, current and longest streak, next health milestone, achievements |
| SOS craving button | Urge strength and trigger, guided breathing (4-7-8 / box), memory game, "remind me why", tips, text a friend, 5 minute "ride the wave" timer, logs the outcome |
| Slips | Compassionate slip logging that never erases total progress, reflection, trigger-matched tips |
| Insights | Cravings per day, intensity trend, riskiest hour, top triggers, resist rate, mood trend, plain-language insights |
| Taper plan | Week-by-week step-down schedule to a quit date, daily allowance tracking |
| NRT tracker | Patch / gum / lozenge / inhaler / spray dose log with a 14 day chart |
| Journal | Free write, daily check-in, guided prompts by day, mood + craving level, tags, photos, voice notes, calendar mood view, full-text search, memories, export to TXT / PDF |
| Health timeline | Recovery milestones from WHO, NHS and CDC guidance |
| Achievements | 21 badges for time, money, cravings beaten, journaling, taper and NRT |
| AI coach | On-device: Gemini Nano (supported phones), or a downloadable local model (Qwen2.5 via MediaPipe), or an offline rules coach. Tool-calling agent that reads your stats, patterns and journal. Weekly reflection |
| Buddies | Connect with friends by invite code, see each other's streaks, cheers, SOS pings, shared weekly reflections (Firebase, opt-in) |
| Notifications | Daily check-in, health milestones, achievements, nudge before your riskiest time |
| Widget | Home-screen widget with days smoke-free, money saved and an SOS button |
| Privacy | SQLCipher-encrypted database (key in Android Keystore), app lock (fingerprint / PIN), no backups, export or delete all data |
| Support | Quitlines and crisis lines by country, tap to call |

## Tech

Kotlin, Jetpack Compose (Material 3), Room + SQLCipher, DataStore, WorkManager, Glance, AndroidX Biometric,
MediaPipe LLM Inference, ML Kit GenAI (Gemini Nano), Firebase Auth + Firestore (buddies only).
No DI framework; see `AppContainer.kt`.

```
app/src/main/java/com/leavesmoke/app/
  data/        Room entities and DAOs, encrypted DB, preferences
  domain/      Quit stats, health milestones, triggers, safety scanner
  feature/     onboarding, dashboard, sos, slip, insights, taper, nrt, journal, milestones,
               achievements, settings, resources
  coach/       On-device AI coach: engines, agent + tools, rules coach, model download
  buddy/       Buddies (Firebase)
  notify/      Notification channels and workers
  widget/      Glance home-screen widget
  security/    App lock
firebase/      Firestore security rules and indexes
```

## Build

Requirements: JDK 17+, Android SDK (platform 36).

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # debug APK
./gradlew assembleRelease     # release APK
```

Release signing: create `keystore.properties` in the project root (never commit it):

```
storeFile=/path/to/leave-smoke-release.jks
storePassword=...
keyAlias=leavesmoke
keyPassword=...
```

Without it, builds are signed with the local debug key. Updates must always be signed with the same key.

## Firebase (buddies)

`app/google-services.json` points at the `leave-smoke` Firebase project. Deploy the Firestore rules in
`firebase/` (see `firebase/README.md`). Enable Anonymous and Google sign-in in Firebase Authentication.

## Disclaimer

Leave Smoke is not a medical device and does not give medical advice. Health timelines are population
averages. Talk to a doctor or pharmacist about nicotine replacement or medication.
