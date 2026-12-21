# AX9

A Kotlin messenger for Android 8+ built with Jetpack Compose, Firebase Authentication, Realtime Database and WebRTC. MIT licensed. Suitable for testing with a small, trusted group.

## Run with your own Firebase project

1. Open the project root in Android Studio with JDK 21, SDK 35 and Build Tools 34.0.0. The wrapper uses Gradle 8.9.
2. Enable Email/Password in Firebase Authentication. Create a dedicated Realtime Database in locked mode. Register Android package `io.github.rheteek.ax9` and download **app/google-services.json** after creating the database. Keep that file local. No service-account key belongs in this app.
3. Inspect **database.rules.json**. Use a new database for AX9. Deploy with `firebase deploy --only database --project YOUR_PROJECT_ID`. This replaces that database’s rules. There is no Cloud Storage or Cloud Functions dependency.
4. Run `./gradlew assembleDebug` (Windows `gradlew.bat assembleDebug`). Install **app/build/outputs/apk/debug/app-debug.apk** on two test devices.
5. Register, then open Profile for your generated @username. Add a phone number with country code and choose who can find it. In New message, tap the info button beside a person to send a friend request. Incoming requests appear above Messages on Home. Accepting adds each person to the other’s contacts. Either can remove the friendship.

### First moderator

Register the owner normally. Copy their exact UID from Firebase Authentication. In the Firebase console's Realtime Database **Data** view create `admins/<that UID>` with Boolean value `true`. Never make the first registrant an automatic administrator. Only trusted console operators can set these roles. Profile → Moderation lists user reports, badge controls and suspension controls. A suspension denies AX9 database access. It does not delete the Auth identity. Use the console to revoke the underlying Firebase sign-in if necessary.

### Emulator and tests

Use Node 22+ and Java 25 for Firebase CLI 16. Gradle uses JDK 21 separately. Install the test tooling with `npm install`. Run `npm test` for an isolated rules suite or `./gradlew testDebugUnitTest` for Kotlin tests. Edit **tools/rules.mjs** and run `npm run rules` to regenerate the deployed policy.

For a local Android test, run `npx firebase emulators:start --project demo-ax9 --only auth,database` and build with `./gradlew -Pax9Lab=true assembleDebug`. Use a standard Android Studio AVD. The lab build has a separate .lab package, omits the Google Services configuration and connects to host ports 9099 and 9000 through 10.0.2.2. A normal build without a Firebase config shows setup instructions. A real project is unnecessary for lab builds.

## Using AX9

* Swipe or tap between **Home**, **Search** and **Profile**. Search checks conversation names, latest messages and the member directory. Tap a person for their profile or the message icon to start chatting. Orbit is in the Home menu and Search.
* On **Profile**, tap the pencil beside your username. Enter a unique name and your current password. AX9 switches sign-in and search to the new username and releases the old one. Deploy the current database rules before upgrading an older build.
* Home shows your status and friends’ visible posts for 24 hours. Tap the plus to replace yours. Tap the edges of a status to move between friends.
* **Messages** combines DMs and groups. The pencil starts a message and the menu creates a group. Long-press a row for pin, mute or delete for your account. Deletion uses a history cutoff. A new message can bring a thread back.
* Swipe a message to reply, double-tap for a heart or tap for all actions. Unsent text stays in memory when you switch chats. Signing out or closing the process clears drafts. Copy text or rewrite your own. Burn removes your message and its in-app media for everyone. It cannot remove copies already saved elsewhere. Tap a photo for full screen and the timestamp area to open its actions.
* Tap the drawing icon beside the composer to draw over messages. Choose a color and line weight, undo or redo, erase a stroke, then send. The strokes scroll with the nearest message. Different fonts or line wraps can change their position on another phone. Tap the drawing label for actions.
* The center profile opens conversation controls. Glacier, Iris, Solar and Rose are personal theme choices. Direct calls use camera and microphone permissions on demand. An icy rim indicates a visible online peer in a DM.
* **Orbit** advertises a random, temporary Bluetooth LE identifier while the screen is active. Both users must run a scan with Bluetooth enabled. Each scan lasts up to 60 seconds. Android 8–11 requires location permission for BLE scanning. The app does not collect GPS coordinates.
* Profile → Check for updates compares the latest public GitHub release with the installed version. It opens the tagged release for user-controlled APK installation. To publish updates, raise versionCode and versionName, sign every release with the same private key, and publish a GitHub release tagged vX.Y.Z with an APK. Forks should change UPDATE_REPO.

## Boundaries for deployment

* Calls work in the foreground with direct WebRTC and Google STUN. There is no TURN relay or background push service. Networks that block direct connections can prevent calls. For a larger deployment, provide a TURN service with short-lived credentials and a trusted incoming-call notification service.
* AX9 stores content in Firebase. It is **not end-to-end encrypted**. Access relies on Auth and database rules. The app restricts chat reads to members, including members of shared groups after a direct block. Profile privacy covers the photo and bio. Display names and usernames are discoverable by signed-in members. A block does not erase earlier messages.
* Firebase authenticates passwords using email. For username and phone sign-in, a password-derived exact lookup address leads to an AES-GCM-encrypted email hint. PBKDF2 runs on-device. Alias records cannot be listed by clients. After changing or resetting credentials, sign in by email to refresh aliases. Self-declared phone numbers can be claimed without proving ownership. Do not use them for recovery or proof of identity. Phone hashes can be guessed. For a public service, replace these indexes with a rate-limited trusted identity service, verify numbers and review the design independently.
* Pictures and AAC clips use Base64 in Realtime Database. Drawings use compact vector strokes limited to 48,000 encoded characters. The client limits normal uploads to about 265 KB before encoding, profile images to 75 KB, and voice clips to 50 seconds. The latest status expires from view after 24 hours and is overwritten by the next. There is no scheduled cleanup. Active chats load the last 80 messages initially. Per-person listeners, unbounded history and media downloads consume free quota. Monitor Usage, limit sign-ups and plan cleanup before growing.
* No paid services are required to build this demo. Before untrusted public use, add abuse controls and App Check, test with two real devices, audit security rules and publish a separately signed release. Never commit private signing material.

## License

Source under MIT. Android, Firebase, Jetpack Compose and the WebRTC library remain subject to their respective licenses.
