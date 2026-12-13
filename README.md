# Dinner Planner

A weekly dinner planner for 3 people. Each week it offers 14 recipes (every meat type included) from a pool of 35. You pick one per night, and it builds a shopping list rounded to Asda pack sizes with rough prices against your budget. It learns from the recipes you skip, and supports favourites, takeaway nights, nights turned off and carrying ingredients over to next week.

## Install on Android

Download `DinnerPlanner.apk` from the latest release on your phone and open it. Allow "Install unknown apps" if Android asks.

## Build

`index.html` is the whole app. `android/build.sh` wraps it into a signed APK (needs `aapt`, `dalvik-exchange`, `zipalign`, `apksigner`, `android-sdk-platform-23` and a JDK, all from Ubuntu's apt). The signing keystore is not in the repo, so keep your own copy.

## Updates

The app checks this repository's `main` branch each time it opens.

- **Planner changes:** edit `index.html` and push to `main`. Installed apps download it in the background and offer "Reload now". No reinstall needed.
- **App changes** (anything under `android/`): raise `versionCode` and `versionName` in `android/AndroidManifest.xml`, run `android/build.sh` with the **same** `release.keystore`, set `version.json` to the same `versionCode`, then commit `DinnerPlanner.apk` and `version.json` together. Installed apps offer "Install" and Android asks to confirm. An APK signed with a different key will not install over the old one.
