# Ridgeline

An Android app for off-track hiking: topographic maps, a true-north compass, GPS track recording, and waypoints. Use it without an account, or sign in to sync your waypoints and tracks.

Built with Kotlin and Jetpack Compose, with Firebase for sign-in and sync.

> Ridgeline is an aid, not a safety device. Carry a paper map and compass, and know how to use them.

## Build it

You need JDK 21 and the Android SDK for API 37.

1. Create a [Firebase](https://console.firebase.google.com/) project and add an Android app with the package name `space.wanderstories.ridgeline`.
2. Add your signing key's SHA-1 and SHA-256 fingerprints to that app. `./gradlew signingReport` prints the ones for debug builds.
3. Turn on Google sign-in under Authentication.
4. Create a Firestore database. Put its ID in `app/src/main/res/values/firestore_config.xml` and `firebase.json`, then deploy the rules with `firebase deploy --only firestore:rules`.
5. Download `google-services.json` into `app/`. Git ignores it, and the build stops with an error without it.
6. Run:

```bash
./gradlew assembleDebug testDebugUnitTest
```

## Release

See [docs/play-store/RELEASING.md](docs/play-store/RELEASING.md) for signing, the Google Play listing and the Play Console forms.

## Bugs and ideas

Email [ridgeline@luenwarneke.com](mailto:ridgeline@luenwarneke.com) or [open an issue](https://github.com/Luen/Ridgeline/issues/new). Issues are public, so leave out your location and other personal details. The app has both options at the bottom of the Tools tab, next to its version number.

## Known limitations

- A recording continues with the screen off or another app open, but it is lost if you close Ridgeline from the recent apps list or Android ends the app.
- OpenStreetMap's standard layer can't be downloaded for offline use, because its [tile policy](https://operations.osmfoundation.org/policies/tiles/) prohibits it.

## Licence

The code is under the [MIT licence](LICENSE). Some material has its own terms:

- The JetBrains Mono, Plus Jakarta Sans and Space Grotesk fonts are under the SIL Open Font License. See [third_party/fonts](third_party/fonts).
- Maps are © OpenStreetMap contributors and © OpenTopoMap (CC-BY-SA), or from USGS The National Map.

See also the [privacy policy](PRIVACY.md).
