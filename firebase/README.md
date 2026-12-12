# Firebase setup for Buddies

Buddies is the only part of Leave Smoke that talks to a server. It runs on the free Spark plan and
uses only **Firebase Authentication** (anonymous, optionally linked to Google) and **Cloud Firestore**.
No Cloud Functions, no push notifications. The journal never syncs; only the opt-in summary
(name, emoji, streak dates, milestones and the events people choose to send) is stored.

Project: `leave-smoke` (Android package `com.leavesmoke.app`).

## One-time console setup

1. **Firestore**: Firebase console > Build > Firestore Database > Create database (production mode,
   pick the region closest to your users).
2. **Anonymous sign-in**: Build > Authentication > Sign-in method > Anonymous > Enable.
   Buddies cannot start without this ("Buddies isn't switched on for this app yet").
3. **Rules**: deploy `firestore.rules` (see below).
4. Optional, **Google linking** (lets people keep their buddies after reinstalling):
   - Authentication > Sign-in method > Google > Enable (set a support email).
   - Project settings > Your apps > Android app: add the SHA-1 (and SHA-256) fingerprints of the
     debug and release signing keys (`./gradlew signingReport`).
   - Download the new `google-services.json` and replace `app/google-services.json`. It should now
     contain an `oauth_client` entry with `client_type: 3`. The Gradle plugin turns that into the
     `default_web_client_id` string, which the app looks up at runtime. Until then the app hides the
     button and shows "Google linking will be available soon".
5. Optional, **cleanup of unused invites**: Firestore > TTL policies > add a policy on collection
   group `invites`, field `expiresAt`. Expired codes can never be redeemed either way.

No composite indexes are needed (`firestore.indexes.json` is empty on purpose): the app only uses an
`array-contains` query on `buddyships.members` and an `orderBy(createdAt)` on each feed, which
Firestore indexes automatically.

## Deploying the rules

### Option A: paste in the console

1. Open Firebase console > Firestore Database > **Rules**.
2. Replace everything with the contents of `firebase/firestore.rules`.
3. Click **Publish**. (The Rules Playground on the same page can simulate single reads and writes.)

### Option B: Firebase CLI

```sh
npm install -g firebase-tools        # once
firebase login                       # once
cd firebase
firebase deploy --only firestore     # rules + indexes, project from .firebaserc ("leave-smoke")
# or only the rules:
firebase deploy --only firestore:rules
```

## Testing the rules locally

`rules-test/rules.test.js` runs 63 allow/deny checks (profiles, invites, the join transaction,
blocking, feed events, reflections, reports) against the Firestore emulator. Needs Node 18+ and Java 11+.

```sh
cd firebase
npm --prefix rules-test install
npx --prefix rules-test firebase emulators:exec --project leave-smoke-test --only firestore "node rules-test/rules.test.js"
```

## Known limitations

These are documented at the top of `firestore.rules` too:

- The 10-buddy limit is enforced by the app, not the rules (rules cannot count documents). Each
  person has one active invite at a time and the invite records the owner's buddy count.
- Weekly reflection answers are hidden in the app until you answer yourself, but both answers are
  readable by both buddies in the database. This is a UI rule, not cryptographic.
- Reports (`reports/{id}`) are write-only for clients. Review them in the console.
- Deleting a Google-linked account may require a fresh Google sign-in; the app asks for it. Data
  is deleted first either way.
