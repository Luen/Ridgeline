# Releasing on Google Play

**Status, 30 December 2026:** version 3 (1.1.1) is on the internal testing track only. It is not public, and Google has not reviewed it. The setup forms and store listing are filled in, and the closed test uses the Alpha track.

## Before the first release

- [x] Add `space.wanderstories.ridgeline` as an Android app in the existing Firebase project, and put the new `google-services.json` in `app/`.
- [x] Create an upload key, and back it up somewhere safe:
  ```bash
  keytool -genkeypair -v -keystore ~/ridgeline-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
  ```
- [x] Add the upload key's SHA-1 and SHA-256 to Firebase. After the first upload, also add the fingerprints of **every Play app signing key** listed in Play Console. This app has three: classical, post-quantum and previous. Without the right one, Google sign-in fails in copies installed from Google Play.
- [x] Make this repository public, or host `PRIVACY.md` elsewhere and update `privacy_policy_url` in `strings.xml`. The in-app link returns a 404 error until then.
- [x] Check that the publisher named in `PRIVACY.md` matches your Play developer name.
- [x] Set a public developer contact email in Play Console. The privacy policy sends deletion requests there.
- [ ] Finish Android developer verification and register the package name.
- [ ] If this is a personal developer account created after 13 November 2023, run a closed test with at least 12 testers for 14 days in a row.

## Build the bundle

Increase `versionCode` in `app/build.gradle.kts` for every upload, because Google Play rejects a number it has already received. The next upload needs at least 4. Then:

```bash
export KEYSTORE_PATH="$HOME/ridgeline-upload.jks"
read -rs STORE_PASSWORD && export STORE_PASSWORD
export KEY_PASSWORD="$STORE_PASSWORD"
./gradlew bundleRelease
```

The bundle is written to `app/build/outputs/bundle/release/app-release.aab`. If `KEYSTORE_PATH` is not set, it is unsigned and Google Play will reject it. Set `KEY_ALIAS` if your alias is not `upload`.

Before uploading, install the release build on a phone and test sign-in, saving a waypoint, recording a track with the screen off, restarting the app, and deleting a test account.

Google Play may warn that the bundle has no native debug symbols. That does not block a release.

## Install from the internal test

1. The tester's Google account must be on the email list selected under **Internal testing > Testers** in Play Console.
2. Open the tester link, also on that page, and accept the invite with that account.
3. On the phone, uninstall any copy that did not come from Google Play. It is signed with a different key, so the Play version cannot install over it. Check the Logbook for unsynced tracks first, because uninstalling deletes them.
4. Install from Play Store, using the same Google account.

If Play Store says "Item not found", check which account it is using. On a phone with several accounts, it may not be the one that accepted the invite.

Until Google reviews the app, testers see the name `space.wanderstories.ridgeline (unreviewed)`.

## Store listing

**App name:** Ridgeline

**Short description:** Topo maps, compass and GPS tracks for off-track hiking.

**Full description:**

> Ridgeline helps you find your way off the marked trail.
>
> • Topographic maps from OpenTopoMap and USGS, plus OpenStreetMap
> • Save a map area before you lose signal (OpenTopoMap and USGS layers)
> • True-north or magnetic compass with bearing lock
> • Record GPS tracks with distance and elevation, even with the screen off
> • Save waypoints for camps, water, passes and hazards
> • Plan routes and estimate walking time by terrain
> • Coordinates in decimal degrees, DMS, UTM and MGRS
> • Import and export GPX
> • Use it without an account, or sign in with Google to sync waypoints and tracks
>
> Ridgeline is free and open source, with no ads.
>
> Ridgeline is an aid, not a safety device. Always carry a paper map and compass.

**Graphics:** `icon-512.png`, `feature-graphic-1024x500.png` and four phone screenshots are in this folder. The screenshots use a sample route at Cradle Mountain, so they show no real user location. Leave out the waypoint list, which shows the distance from the phone.

## Play Console forms

**Privacy policy URL:** `https://github.com/Luen/Ridgeline/blob/main/PRIVACY.md`

**Account deletion URL:** `https://github.com/Luen/Ridgeline/blob/main/PRIVACY.md#delete-your-account`

**App access:** reviewers can tap **Continue without an account** and use everything except sync and account deletion. The form also has a required tick box saying the details give access to **all** features, which is only true if you also supply a test Google account.

**Data safety** (as saved on 30 December 2026):

| Data type | Collected | Shared | Purpose |
|---|---|---|---|
| Name, email address, user IDs | Yes, optional (only if the user signs in) | No | Account management, app functionality |
| Approximate location (map tile requests reveal the viewed area and IP address) | Yes, required | Yes, with the map providers | App functionality |
| Fitness info (recorded hiking tracks) | Yes, optional | No | App functionality |
| Precise location | Yes, optional (only when a signed-in user saves a waypoint or track) | No | App functionality |
| Other user-generated content (names and notes) | Yes, optional | No | App functionality |

Data is encrypted in transit, and users can ask for it to be deleted. The profile photo link is not declared as a photo.

**Health apps:** Activity and fitness. **Category:** Maps & navigation.

**Precise location declaration:** from 27 January 2027, apps that target API 37 must justify `ACCESS_FINE_LOCATION` ([Google's notice](https://support.google.com/googleplay/android-developer/answer/16909972)). Suggested reason:

> Ridgeline is a navigation app. It shows the user's live position on a topographic map and records GPS tracks continuously while in use. Approximate location is not accurate enough to navigate off-track, and a one-time location button cannot support continuous position updates or track recording. Location is used only while the app is open or while the user is recording a track, which shows a notification.

**Foreground service declaration:** the app uses the `location` type. Play Console asks for a description and a video link. Record a short video that starts a recording, leaves the app, shows the notification, and returns to the app. Suggested description:

> The user taps Record Track to record their hike. The service keeps GPS running while the screen is off or another app is open, so the track has no gaps. A notification shows throughout, and the service stops when the user saves or discards the track. If it were interrupted, part of the hike would be missing.

**Ads:** none. **Content rating** and **target audience:** 18 and over. The content rating came out as the lowest age rating in every region, with "Shares location". **Trader status:** does not apply to this app.
