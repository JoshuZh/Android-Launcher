# Perch

An Android home launcher with two styles: a customisable icon grid (in the spirit of Nova) and a minimal alphabet list (in the spirit of Niagara). Kotlin and Jetpack Compose, Android 8.0 and up. No ads, no trackers and no internet permission.

## What it does

- **Icon grid:** pages, a dock that blends into the wallpaper (or sits on a frosted panel), drag and drop, folders, widgets you can resize, a small or large clock, grid from 3×4 to 7×9
- **Perch widgets:** clock, analog clock, date, month, battery, note, music controls, suggested apps and a search bar. Each one can be styled: background (none, glass or a colour), opacity, text colour, font and corners
- **Smart stack:** several widgets in one spot. Swipe up and down to flip, or let it turn by itself: music while something plays, the battery while charging or low, and the date, apps or note as the day goes on
- **Minimal list:** up to eight favourites, plus an alphabet rail for everything else
- **App drawer:** swipe up; apps are sorted into categories on the phone itself, with your most used on top
- **Search:** tolerates a typo, matches initials (`ym` finds YouTube Music), does sums, hands off to the web or app store
- **Icons:** icon packs made for Nova or ADW, six shapes, size, Material You themed icons (Android 13+)
- **Gestures:** swipe down, double tap and pinch, each set to an action or an app
- **Motion:** icons sink and spring back when pressed, apps grow out of their icon, folders zoom open over a softened home screen, icons wobble while you move things and each new spot ticks gently
- **Also:** app quick actions, notification dots, hidden apps, renaming, work profiles, backup and restore

## Install

Copy the APK to the phone and open it, or run `adb install perch.apk`. Then choose Perch as the home app when asked.

Two features need a switch in Android's settings, both linked from Perch settings:

- Lock screen gesture: turn on **Perch gestures** under Accessibility
- Notification dots: allow notification access

On Android 13 and later these switches are greyed out for apps installed from a file. Open App info for Perch, tap the three dots and choose **Allow restricted settings** first.

## Build

Needs JDK 17 or later and the Android SDK (platform 37.1).

    ./gradlew :app:assembleDebug        # app/build/outputs/apk/debug
    ./gradlew :app:testDebugUnitTest    # layout, search, icon and touch tests
    ./gradlew :app:assembleRelease      # signed if keystore.properties exists

Keep `perch.jks` and `keystore.properties` safe and out of git. Android only accepts an update signed with the same key.

## Where things are

| Path | Holds |
|---|---|
| `data/HomeLayout.kt` | What is where on the home screen, and every rule for moving it. Plain Kotlin, no Android |
| `data/Settings.kt`, `data/JsonStore.kt` | Preferences, and saving them |
| `apps/` | Installed apps, categories, icon drawing and icon packs |
| `search/` | Ranking and the calculator |
| `data/Gadgets.kt`, `ui/Gadgets.kt`, `ui/GadgetEditor.kt` | Perch's own widgets, the smart stack's choice, and the style editor |
| `widgets/`, `system/` | Widget hosting, launching, notification dots, music and battery, the gesture service |
| `ui/HomeState.kt` | What is open, held or being dragged |
| `ui/GridHome.kt`, `ui/ListHome.kt` | The two home styles |
