# BT Send

Adds **"Send via Bluetooth"** to the Android share menu for **any** file type
(.kml, .kmz, .gpx, anything). No root needed.

Files the phone's Bluetooth normally refuses are sent with an extra ending:
`track.kml` arrives as `track.kml.xml`, `map.kmz` as `map.kmz.zip`.
Delete the extra ending on the receiving phone. Photos, PDFs and other
supported files keep their name.

## How it works
Android hides Bluetooth from the share menu for file types that aren't on its
list. This app appears for every file, copies it to its own cache, and opens
the phone's normal Bluetooth device picker directly, which skips that list.
Some phones (e.g. Oukitel) also check the file name's ending, which is why
unsupported files get .xml, .txt or .zip added while sending.

The receiving phone still decides what it accepts. Phones that accept all
types (Samsung, Xiaomi and others) receive anything. A stock-Android phone may
still refuse some types.

## Build the APK on GitHub (free, no computer setup)
1. Create a free account at github.com and click **New repository**
   (any name, Public or Private) → **Create repository**.
2. Click **uploading an existing file** and drag in everything from this folder
   (`app`, `build.gradle`, `settings.gradle`, `gradle.properties`, `README.md`).
   Click **Commit changes**.
3. Add the build file: **Add file → Create new file**, name it
   `.github/workflows/build.yml`, paste the contents of that file from this
   folder, and click **Commit changes**.
   (Skip this if the `.github` folder already uploaded in step 2.)
4. Open the **Actions** tab. A "Build APK" run starts; wait for the green tick
   (about 3–5 minutes). If nothing runs, click **Build APK → Run workflow**.
5. Click the finished run and download **BtSend-apk** under *Artifacts*.
   It's a zip with `app-debug.apk` inside.

## Install and use
1. Copy `app-debug.apk` to the phone and tap it to install
   (allow installs from your file manager when asked).
2. Share any file → choose **Send via Bluetooth** → pick the other phone.

The app has no icon in the app list; it only shows up in the share menu.
