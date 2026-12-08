# Pip Tracker (Android)

Your tracker, wrapped with Capacitor, plus a native focus blocker.

## Build the APK (no Android Studio needed)
1. Push this folder to a GitHub repo (branch `main`).
2. Open the **Actions** tab, run **Build Android APK** (it also runs on every push).
3. Download the `pip-tracker-debug-apk` artifact, unzip it, and install `app-debug.apk` on your phone
   (allow "install unknown apps" for your browser or Files app).

## Before first use: lock the database
Do **SECURITY-SETUP.md** (about 10 minutes). The app now signs in with email and password, and the Firestore rules in `firestore.rules` only allow your own account.

## Check-ins
Notifications are sent by the app itself (alarms on the phone, with buttons that log without opening the app). ntfy and the GitHub Actions check-in job are no longer needed. Allow notifications and exact alarms from the Check-ins sheet.

## First run
Open the lock button, then **Focus session**. It walks you through:
- **Accessibility**: Settings > Accessibility > Pip Tracker > On (required)
- Display over other apps, and unrestricted battery (recommended; on Xiaomi/Samsung/OnePlus this keeps the blocker alive)

## Editing the tracker
The whole web app is `www/index.html`. Edit it, push, and the workflow rebuilds the APK.

## Where things live
- `android/app/src/main/java/com/pip/tracker/`
  - `FocusAccessibilityService`: notices which app is in front and covers disallowed ones
  - `BlockActivity`: the "stay with it" screen, with the wait before you can leave early
  - `FocusBlockerPlugin`: the bridge the web page calls
  - `FocusPrefs`: session state
  - `Nudge`, `NudgePlugin`, `NudgeReceiver`, `NudgeActionReceiver`, `BootReceiver`: scheduled check-in notifications

## Alarms (Android only)
`PipAlarm`, `AlarmReceiver`, `AlarmService`, `AlarmActivity`, `AlarmActionReceiver`, `AlarmPlugin`: clock-style alarms set with `setAlarmClock`, ringing on the alarm volume from a media-playback foreground service, with a full-screen screen over the lock screen. Used for timetable blocks ("Your day") and goal reminders 3 times a day. Settings: ⏰ in "Your day", "Goal alarms" in Your goals, or the Check-ins sheet.

## Focus: reason + password gate
In the Focus screen, "To open another app anyway" can require a reason (10+ different words, never saved) and/or a session password (stored only as a salted SHA-256 hash). A correct answer opens that one app for 5 min, 15 min or the rest of the session; the password can also be required to end early.

## App usage (Android only)
`UsagePlugin` reads per-app screen time (usage access) when you open the app. Habits can be linked to apps (Habit settings > Sync with apps, or tap an app in the Phone app usage card). Linked time shows as read-only "auto" blocks on that habit. Summaries are saved to your Firestore so the web and iPad versions can show the charts too.

## iPad / iPhone / any browser
The same `www/` folder is also a home-screen web app. `.github/workflows/pages.yml` publishes it to GitHub Pages. See IPAD-SETUP.md.
