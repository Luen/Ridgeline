# Ridgeline privacy policy

Last updated: 28 December 2026

Ridgeline is an open-source Android app for backcountry navigation, published by Luen Warneke. This policy covers what the app collects, why, and how to delete it.

## What Ridgeline collects

| Data | Why | Where it is kept |
|---|---|---|
| Google account details: name, email address, profile photo link and a user ID | To sign you in and keep your data separate from other people's | Firebase Authentication (Google) |
| Waypoints and tracks you save: names, notes, coordinates, elevations and times | To show them in your logbook and sync them to your devices | Cloud Firestore (Google), with a copy on your device |
| Your precise location while the app is open, and while you are recording a track, even if the screen is off or you are using another app | To show your position, work out magnetic declination and record tracks | On your device only, unless you save it in a waypoint or track |
| App settings and downloaded map tiles | To remember your preferences and show maps without signal | On your device only |

A notification shows while a track is being recorded. Ridgeline does not use your location in the background at any other time.

Compass, motion and barometer readings are used on your device and are not sent to us. Ridgeline has no advertising and no analytics, and we do not sell your data.

If Android backup is turned on, Android may include Ridgeline's on-device data in your own device backup.

## Who else receives data

- **Google** provides sign-in, account storage and data sync. See the [Firebase privacy information](https://firebase.google.com/support/privacy).
- **Map providers** receive your IP address and the map area being viewed when a tile is downloaded: [OpenTopoMap](https://opentopomap.org/about), [OpenStreetMap](https://osmfoundation.org/wiki/Privacy_Policy) or the [US Geological Survey](https://www.usgs.gov/privacy-policies), depending on the layer you choose. They do not receive your name, email or saved data.
- **Apps you share with** receive your coordinates or tracks when you use a share or export button.

Data is encrypted in transit. Access rules restrict each account to its own waypoints and tracks.

## Keeping and deleting your data

Your data is kept until you delete it. You can delete individual waypoints and tracks in the Logbook.

### Delete your account

In the app, open **Tools**, tap **Delete account**, and confirm with Google. This permanently deletes your account and all your saved waypoints and tracks.

If you no longer have the app, email the developer address shown on Ridgeline's Google Play listing, from the email address you signed in with, and ask for your account to be deleted. The same data will be deleted.

Uninstalling the app does not delete your account.

## Contact

For privacy questions, use the developer email address on Ridgeline's Google Play listing. Please don't post personal details in public GitHub issues.
