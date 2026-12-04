# YourChat Room — Android starter project

A modern Android voice-room starter using **Kotlin + Jetpack Compose**, **Firebase Authentication/Firestore**, and **LiveKit** for real-time audio.

## Included
- Email/password registration and login
- Public room list from Firestore
- Create public or private room records
- Voice-room screen with mic mute and leave controls
- LiveKit token-service starter (`backend/`)

## Important status
This is a starter project, not a signed APK. Real-time voice requires your own Firebase project and a deployed, secured LiveKit token service. Private-room invitation/access control, moderation, chat messages, profile photos, push notifications, abuse reporting, and production hardening are not yet implemented.

## Open in Android Studio
1. Create a Firebase project at https://console.firebase.google.com/
2. Add an Android app with package name `com.yourchatroom.app`.
3. Enable **Authentication > Email/Password** and create a **Cloud Firestore** database.
4. Download `google-services.json` and place it in the `app/` folder.
5. Publish the rules in `firestore.rules` to Firestore.
6. Open this folder in Android Studio and sync Gradle.

## Configure real-time voice
1. Create a LiveKit Cloud project (or self-host LiveKit).
2. In `backend/`, run `npm install`.
3. Set environment variables:
   - `LIVEKIT_URL` (your LiveKit WebSocket URL, e.g. `wss://...`)
   - `LIVEKIT_API_KEY`
   - `LIVEKIT_API_SECRET`
4. Deploy `backend/server.js` behind HTTPS.
5. In `MainActivity.kt`, replace `https://YOUR_TOKEN_SERVER_URL` with your deployed token endpoint.
6. Before public launch, secure `/token` by verifying Firebase ID tokens and checking room membership/invitation. Never put the LiveKit API secret in the Android app.

## Build APK
In Android Studio: **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
For a release, configure signing and test on multiple physical Android devices.

## Notes
- Room visibility is currently represented in Firestore; private room invitation/join authorization needs a backend check before release.
- The sample room listener displays public rooms. Add a separate invite/deep-link flow for private rooms.
- The app requests microphone permission at startup. Consider requesting it contextually before joining a voice room for a polished release.
