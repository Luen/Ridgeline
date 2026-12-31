# Guide for AI agents

Ridgeline is an Android app for off-track hiking: topographic maps, a compass, GPS track recording, and waypoints that sync through Firebase. It is one Gradle module, `app`, written in Kotlin and Jetpack Compose.

People may rely on it where there is no signal. Treat wrong positions, lost tracks and misleading status messages as serious bugs.

Read [README.md](README.md) for setup and [RELEASING.md](docs/play-store/RELEASING.md) for signing, the store listing and the Play Console forms.

## Rules

- **Never commit** `google-services.json`, signing keys, passwords, or real users' emails, IDs or locations.
- **Don't change the Firestore database ID.** It starts with `ai-studio-` because the project began in Google AI Studio, but it names the live database. It appears in `firestore_config.xml` and `firebase.json`.
- **Don't change the application ID**, `space.wanderstories.ridgeline`. Firebase and Google Play are tied to it.
- **Don't bring back AI Studio files**, such as `metadata.json`, `.env.example` or the Secrets plugin. Its GitHub sync was disconnected on purpose.
- **Keep the map credits and the tile User-Agent.** The tile providers require them.
- **Keep offline downloads off for OpenStreetMap.** Its tile policy prohibits them. See `MapLayerType.allowsOfflineDownload`.
- **Keep Copy and Share SOS disabled until `hasGpsFix` is true.** They once shared placeholder coordinates.
- **Don't `.await()` a Firestore write directly.** Offline it never finishes. Use `WriteTracker`, which reports whether the write synced or is queued.
- **Don't log emails, user IDs or document paths.** Use `handleFirestoreError`.
- **Get the owner's approval** before merging, publishing, deploying Firestore rules or deleting live data. The Firebase project is shared with another app, so deleting a user there can affect that app too.

## Where things are

Source is in `app/src/main/java/space/wanderstories/ridgeline/`.

| Path | Contents |
|---|---|
| `ui/RidgelineViewModel.kt` | Most app state and logic: recording, GPX import, navigation, offline maps |
| `ui/RidgelineApp.kt` | App shell, sign-in state, permissions and tab navigation |
| `ui/map`, `ui/compass`, `ui/logbook`, `ui/tools` | One folder per tab |
| `auth/GoogleAuthHelper.kt` | Google sign-in, sign-out and reauthentication |
| `data/NavigationRepository.kt` | All Firestore reads and writes, and account deletion |
| `data/LocalLogbookRepository.kt` | Waypoints and tracks for people without an account, as one JSON file each in `filesDir/logbook` |
| `data/Models.kt` | Data classes and map layers |
| `recording/RecordingService.kt` | Keeps GPS running while recording off screen. It holds no track data; that is in the view model |
| `domain/` | Coordinates and GPX export (`GeoMath`), GPX import (`GpxParser`), map tiles (`TopoTileManager`), which tiles an offline download needs (`OfflineTilePlan`) |
| `sensors/BackcountrySensorManager.kt` | GPS, compass and barometer |
| `firestore.rules` | Database access rules |

People can use the app without an account. Both repositories implement `LogbookRepository`. When someone signs in, `moveTo` copies their local items to the account with the same ID and date, and deletes each one from the phone only after the server confirms it.

For signed-in users, data is stored at `users/{uid}/waypoints/{id}` and `users/{uid}/tracks/{id}`. The rules check the exact set of fields, so adding a field means changing the model, both repositories and the rules together. The rules allow 500 points per track; the repository reduces longer tracks to 480.

## Build and check

You need JDK 21, the Android SDK for API 37, and `app/google-services.json`. The build stops without that file, so ask the owner for it instead of inventing one.

```bash
./gradlew assembleDebug testDebugUnitTest
./gradlew lintRelease
```

- Unit tests run on API 36, pinned in `robolectric.properties`, because Robolectric did not support API 37 when this was set up.
- Test coverage is thin: coordinates, offline writes, phone-only storage and the recording service. Don't take passing tests as proof that a feature works.
- `firestore.test.js` tests the database rules, but the repository has no `package.json`. You need Node, `@firebase/rules-unit-testing` and the Firestore emulator on port 8085.
- Run one Gradle build at a time. A clean build can take many minutes.

**Release builds** shrink code with R8, so test them separately from debug builds. Firestore fills the model classes by reflection, so check that waypoints and tracks still load.

Without `KEYSTORE_PATH`, `assembleRelease` and `bundleRelease` succeed but produce **unsigned** files. Signing variables must be set in the same terminal session that runs Gradle. The owner holds the upload key and its password, and has a private script outside this repository that signs builds; never ask for the password in chat.

Version 3 (1.1.1) has been uploaded to Google Play, so raise `versionCode` before the next upload. See the release guide for the current status.

## Testing on a phone

- **Continue without an account** opens everything except sync and account deletion. Those need a Google account, and the signing key's fingerprints must be in Firebase. The debug, upload and Google Play signing keys were all added by December 2026.
- A copy from Google Play and one you build are signed with different keys, so neither installs over the other. Uninstalling deletes unsynced tracks, so check the Logbook and ask the owner first.
- The owner may be using the phone. Before **every** tap, check that Ridgeline is in front:

  ```bash
  adb shell dumpsys activity activities | grep -m1 topResumedActivity
  ```

- Find buttons with `adb shell uiautomator dump`, not fixed coordinates. The dump sometimes fails while the screen is changing, so retry it.
- Note what is in the Logbook before you start, and delete only the test data you added.
- To see whether GPS is really on, look for the app under `gps provider` in `adb shell dumpsys location`. The recording timer is not evidence.
- The app only asks for a new position after 1.5 m of movement, so a phone on a desk records one point. Checking that points arrive needs a walk.
- After `adb shell am force-stop`, wait a few seconds before opening the app. Reopening it at once can leave it without GPS.
- If you turn off Wi-Fi or mobile data for an offline test, turn it back on, even if the test fails.
- Deleting an account is permanent. Use a test account, and get approval first.

## Known problems

Seen on a Pixel 11 Pro with the 1.0 release build, December 2026:

1. **GPX export shares plain text**, not a `.gpx` file. The content is valid.
2. **Google's account chooser opens straight after signing out or deleting an account.** After a deletion, choosing an account creates a new, empty one. The cause is `attemptAutoSignIn` in `AuthScreen`.
3. **The offline tile count can be out of date.** It showed 0 while tiles were stored, which also disables the Clear button.

Found by reading the code, not reproduced:

- Offline maps are in `cacheDir`, which Android can clear when storage is low.
- A recording in progress is only held in memory, so it is lost if Android ends the app or someone closes it from the recent apps list.
- Signing out and back in within a few seconds may leave an error in the Logbook until the app restarts.

## What has been tested

On the same phone and build: sign-in, all three online map layers, saving and deleting waypoints, offline USGS maps, recording (start, pause, resume, save), GPX import, the exported GPX content, and account deletion.

After the recording fixes, on the same phone: GPS stays requested during a recording with another app open and with the screen locked, and stops when the recording ends. The recording notification, pausing, resuming, discarding and saving online work. A track saved offline survives an app restart and syncs once.

The Google Play copy of version 3 (1.1.1), on the same phone: GPX import, the version line, the feedback email draft and the GitHub issue link work.

The Google Play copy of version 2 (1.1), on the same phone: updating from 1.0 keeps the sign-in. Without an account, a waypoint and a track save, survive a restart, and move to the account after signing in.

The Google Play copy of version 1 (1.0), from internal testing: it installs from Play Store on the same phone, and the owner confirmed that Google sign-in works. 

**Not tested:** saving the area on screen at every zoom level (`OfflineTilePlan` has unit tests, but no phone test), stopping a map download, recording while actually moving, deleting an account that has saved tracks, and any other phone or Android version.

Update this file when you fix a problem or test something new.
