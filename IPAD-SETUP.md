# Pip on the iPad

The iPad version is a home-screen web app. It opens full screen with its own icon, works offline once opened, and uses the same Firebase login and data as your phone. No Mac, Xcode or Apple developer account is needed.

## 1. Publish it (once, about 5 minutes)
1. In your GitHub repo, go to **Settings > Pages**. Under **Build and deployment**, set **Source** to **GitHub Actions**.
   (Free GitHub accounts need the repo to be **public** for Pages. The repo has no secrets: the Firebase key is public by design and the data is locked by your rules.)
2. Add the new files to the repo (`www/manifest.webmanifest`, `www/sw.js`, the three icon PNGs, the updated `www/index.html`, and `.github/workflows/pages.yml`) and push.
3. Open **Actions > Publish web app** and wait for the green tick. Its page shows the site address, like `https://YOUR-NAME.github.io/pip-tracker/`.

## 2. Allow the address in Firebase
Firebase console > Authentication > Settings > **Authorized domains** > **Add domain** > `YOUR-NAME.github.io` (just the host, no path). Without this, sign-in fails on the iPad.

## 3. Install on the iPad
1. Open the address in **Safari** (it must be Safari, not Chrome).
2. Tap the **Share** button > **Add to Home Screen** > **Add**.
3. Open Pip from the home screen, type your password, and tick "Remember this device".

## What works and what doesn't on iPad
- Works: everything in the tracker (plan, timers, charts, tree, AI coach, goals, memories), offline opening, the same data as your phone.
- Not available: **app blocking for focus sessions** (iPadOS doesn't let apps do this without special Apple approval) and **background check-in notifications** (those need a native app or a push server). In-app check-ins still appear while Pip is open.
- Updates: push to GitHub and the site updates. Close and reopen the app to pick it up.

## Later, if you want a real App Store / TestFlight app
That needs a Mac with Xcode (or a cloud Mac build) and a paid Apple Developer account ($99/year). The same `www/` folder can be wrapped with Capacitor for iOS. Ask and I'll set up that project.
