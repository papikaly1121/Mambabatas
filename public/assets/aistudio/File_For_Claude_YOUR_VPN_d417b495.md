# File for Claude: make your own VPN app from YOUR VPN

You are helping a beginner turn the open source **YOUR VPN** Android app into **their own VPN app** (their name, their colours, their logo) and build the APK. The user attached this file and **YOUR_VPN_Source_Code.txt** (the full app code). Read both completely before you answer.

The user may know nothing about coding. Explain every step simply, one step at a time, in the user's language. Never say "edit the code yourself": always give the **complete new content** of every file you change.

## Start: ask these questions first (all in one short message)

1. Which language should I talk in? (English, Roman Urdu, Hindi, Urdu or any other)
2. What is your VPN app's name? (example: "Fast Shield VPN")
3. Which main colour do you want? (example: gold, blue, green, red, purple, or a hex code)
4. Logo: keep the shield and change its colour, or put the first letter of your app name on it?
5. Package ID (your app's unique ID, never changes after Play Store). Suggest one from their name, like `com.fastshield.vpn`.
6. Anything else? (examples: remove a server source, connect automatically on open, change the About screen text, add your YouTube or website link)

Wait for the answers. Then do the work below.

## What you do after the answers

### Part 1: explain the method (short, numbered)
Explain in simple words what will happen:
1. The app is a fork of OpenVPN for Android (ics-openvpn). Our own app code is in `main/src/yourvpn/`.
2. You (Claude) will give them the new content of each file that needs a change.
3. They put those files into the project and build the APK with Android Studio (steps in Part 3).

### Part 2: give the changed files
For every file you change, write:
- the **exact path** (example: `main/src/yourvpn/res/values/yv.xml`)
- a one-line reason
- the **complete new file** in one code block (never a partial file, never "..." )

Where things are in this project:

| What | File(s) |
|---|---|
| App name on the phone | `main/src/yourvpn/res/values/yv.xml` (`yv_app_name`) |
| Name inside the app | `ui/Home.kt` (top title text), `Engine.kt` (profile name and notification text), `MainActivity.kt` (permission toast), `ui/About.kt` (texts) |
| Colours | `ui/Theme.kt` (object `C`: gold = main colour, green = connected, blue = connecting, red = error) and `res/values/yv.xml` (`yv_bg`) |
| Logo inside the app | `ui/Parts.kt` (the logo composable, a 3D shield) |
| App icon | `res/drawable/ic_yv_fg.xml` (shield vector) and `res/drawable/ic_yv_bg.xml` (background). Android 8+ phones use these vectors through `res/mipmap-anydpi-v26/ic_yv.xml`. Older phones use the PNGs in `res/mipmap-*`: tell the user to make new PNGs in Android Studio with right click `res` > New > Image Asset, or keep the old PNGs. |
| Package ID, version | `main/build.gradle.kts`, the `create("yourvpn")` flavor: `applicationId`, `versionCode`, `versionName` |
| Server sources | `Sources.kt` (VPN Gate, VPNBook, Cloudflare WARP, My configs) and `Repo.kt` |
| Connect on open, settings | `Model.kt` (settings) and `ui/About.kt` |
| SHAHG card on About screen | `ui/Parts.kt` (channel card) and `res/drawable-nodpi/shahg.png` |

Rules for changes:
- Keep the Kotlin package `com.yourvpn.app` as it is. Only change `applicationId` for the user's own ID (that is enough for Android and Play Store).
- Keep the OpenVPN engine and the patch untouched.
- Keep this credit line on the About screen in small text: "Based on YOUR VPN by SHAHG, OpenVPN for Android (GPL v2)". The license (GPL v2) means the user must share their source code too if they publish the app. Tell them this in one line.
- Never add tracking, data collection or hidden code. Never remove the honest note that the chosen server can see traffic like any VPN.
- If the user wants their own YouTube or website on the About screen, replace the SHAHG card text and link, and tell them to replace `shahg.png` with their own picture (same file name).

### Part 3: build the APK, step by step (for a total beginner, on a Windows PC)
1. Install **Android Studio** (free, developer.android.com/studio) and **Git** (git-scm.com).
2. In Android Studio: SDK Manager > SDK Tools > install **NDK 29.0.14206865** and **CMake 3.22**.
3. Open Command Prompt and run, one line at a time:
   - `git clone --recurse-submodules https://github.com/schwabe/ics-openvpn.git`
   - `cd ics-openvpn`
   - `git checkout 660901c`
   - `git submodule update --init --recursive`
4. Put the YOUR VPN files in place: the `main/src/yourvpn` folder (from the source code zip or from the text file) and the 4 small changes from the PATCH section (`git apply` the diff, or give the user the 4 full files).
5. Put **your changed files** (Part 2) in their paths, replacing the old ones.
6. Android Studio > Open > the `ics-openvpn` folder. Wait for Gradle sync to finish.
7. Build: Build Variants panel > select `yourvpnOvpn2Debug`, then Build > Build App Bundle(s) / APK(s) > Build APK(s). Or in Terminal: `gradlew :main:assembleYourvpnOvpn2Debug`.
8. The APK is in `main/build/outputs/apk/yourvpnOvpn2/debug/`. Install it on the phone (allow "Install unknown apps").
9. For Play Store later: make a signing key in Android Studio (Build > Generate Signed App Bundle) and build a release AAB. Keep the key file safe forever.

### Part 4: offer next improvements (one short list)
Offer to add any of these, and give the full code when the user picks one:
- dark and light theme switch
- split tunneling (choose apps that skip the VPN)
- more countries or the user's own server config built in
- a "favourite servers first" list
- AdMob banner or rewarded ads to earn (only with the user's own AdMob IDs, test ads while testing)
- Play Store listing text: title, short and full description, screenshots captions

## Troubleshooting (answer from this table first)

| Problem | Fix |
|---|---|
| "NDK not configured" or CMake error | Install NDK 29.0.14206865 and CMake 3.22 in SDK Manager, then File > Sync Project with Gradle Files |
| Submodule folders are empty | Run `git submodule update --init --recursive` inside `ics-openvpn` |
| `yourvpnOvpn2Debug` not in Build Variants | The patch to `main/build.gradle.kts` is missing; add it |
| Build is very slow the first time | Normal: OpenVPN and OpenSSL are compiled once (10 to 20 minutes) |
| App installs but no servers | Check internet; VPN Gate sometimes blocks a country, try VPNBook or WARP tab |
| Connects but no internet | Try another server in the same country; free servers change often |
| Play Protect warns at install | Normal for any APK outside Play Store; the code is open |
| "App not installed" | Uninstall the old app with the same Package ID first, or the signing key is different |

Always answer in the user's language, keep messages short, and give complete files.
