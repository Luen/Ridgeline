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
| `data/Models.kt` | Data classes and map layers |
| `domain/` | Coordinates and GPX export (`GeoMath`), GPX import (`GpxParser`), map tiles (`TopoTileManager`) |
| `sensors/BackcountrySensorManager.kt` | GPS, compass and barometer |
| `firestore.rules` | Database access rules |

Data is stored at `users/{uid}/waypoints/{id}` and `users/{uid}/tracks/{id}`. The rules check the exact set of fields, so adding a field means changing the model, the repository and the rules together. The rules allow 500 points per track; the repository reduces longer tracks to 480.

## Build and check

You need JDK 21, the Android SDK for API 37, and `app/google-services.json`. The build stops without that file, so ask the owner for it instead of inventing one.

```bash
./gradlew assembleDebug testDebugUnitTest
./gradlew lintRelease
```

- Unit tests run on API 36, pinned in `robolectric.properties`, because Robolectric did not support API 37 when this was set up.
- Test coverage is thin: mostly `GeoMathTest`. Don't take passing tests as proof that a feature works.
- `firestore.test.js` tests the database rules, but the repository has no `package.json`. You need Node, `@firebase/rules-unit-testing` and the Firestore emulator on port 8085.
- Run one Gradle build at a time. A clean build can take many minutes.

**Release builds** shrink code with R8, so test them separately from debug builds. Firestore fills the model classes by reflection, so check that waypoints and tracks still load.

Without `KEYSTORE_PATH`, `assembleRelease` and `bundleRelease` succeed but produce **unsigned** files. Signing variables must be set in the same terminal session that runs Gradle. The owner holds the upload key and its password; never ask for the password in chat.

## Testing on a phone

- Everything except the sign-in screen needs a Google account, and the signing key's fingerprints must be in Firebase.
- The owner may be using the phone. Before **every** tap, check that Ridgeline is in front:

  ```bash
  adb shell dumpsys activity activities | grep -m1 topResumedActivity
  ```

- Find buttons with `adb shell uiautomator dump`, not fixed coordinates. The dump sometimes fails while the screen is changing, so retry it.
- Note what is in the Logbook before you start, and delete only the test data you added.
- To see whether GPS is really on, look for the app under `gps provider` in `adb shell dumpsys location`. The recording timer is not evidence.
- If you turn off Wi-Fi or mobile data for an offline test, turn it back on, even if the test fails.
- Deleting an account is permanent. Use a test account, and get approval first.

## Known problems

Seen on a Pixel 11 Pro with the 1.0 release build, December 2026:

1. **Recording stops getting GPS when the app leaves the screen.** Android turns GPS off at once, but the timer keeps counting, so the track has a silent gap. A fix probably needs a foreground service of type `location`, with its permissions, notification and Play Console declaration. The listing text and privacy policy would need updating too.
2. **Saving a track offline looks like it failed.** The track is stored and syncs later, but the screen stays on REC with a frozen clock until the phone reconnects, so saving again could create a duplicate. The cause is `.await()` on Firestore writes, which waits for the server. Other writes use the same pattern.
3. **GPX export shares plain text**, not a `.gpx` file. The content is valid.
4. **Google's account chooser opens straight after an account is deleted.** Choosing an account creates a new, empty one.
5. **The offline tile count can be out of date.** It showed 0 while tiles were stored, which also disables the Clear button.

Found by reading the code, not reproduced:

- Offline maps are in `cacheDir`, which Android can clear when storage is low.
- A recording in progress is only held in memory, so it is lost if Android closes the app.
- Signing out and back in within a few seconds may leave an error in the Logbook until the app restarts.

## What has been tested

On the same phone and build: sign-in, all three online map layers, saving and deleting waypoints, offline USGS maps, recording (start, pause, resume, save), GPX import, the exported GPX content, and account deletion.

**Not tested:** recording while actually moving, recording with the screen locked, deleting an account that has saved tracks, and any other phone or Android version.

Update this file when you fix a problem or test something new.
