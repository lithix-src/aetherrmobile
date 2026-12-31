# Install

Back to the [README](../README.md). From a new phone to an app that opens, on a Windows PC. macOS and Linux differ only where it says PowerShell.
The app is in no app store, and there is no download on GitHub yet.

**Nobody has installed it on a real phone yet.** The steps come from Android's and Samsung's own pages, looked up on 2026-12-31, and from building the app on Linux.

| Way | Choose it if |
| --- | --- |
| [Android Studio](#with-android-studio) | You want the newest version, easy updates, and to see what goes wrong. **The best one to begin with** |
| [A cable and an APK](#an-apk-by-cable) | Someone gave you an APK file |
| [The APK on the phone](#an-apk-without-a-computer) | You have an APK file and no cable. Android may make you wait a day |

## What you need

- A phone or tablet with **Android 12 or newer**. It is under **Settings**, **About phone**.
- A cable that carries data. Some only charge. [Wi-Fi](#without-a-cable) works too.
- To use the app afterwards: a station that the phone can reach, as [Join](USE.md#join) says. Installing needs none.

## Prepare the phone

Once, for Android Studio and for the cable:

1. Open **Settings**, **About phone**, and tap **Build number** seven times, until it says that you are a developer. On a Samsung it is one step deeper, under **Software information**.
2. Go back to **Settings**, open **Developer options** (often under **System**), and turn on **USB debugging**.
3. **Samsung only:** if **Settings**, **Security and privacy**, [**Auto Blocker**](https://www.samsung.com/us/support/answer/ANS10003636/) is on, turn it off. It blocks commands over the cable, and apps from outside of a store.
4. Connect the cable and unlock the phone. It asks **Allow USB debugging?** Allow it.

When you are done with installing, turn USB debugging off, and Auto Blocker on again. The app does not need either.

## With Android Studio

You need [Android Studio](https://developer.android.com/studio) **Rabbit 2 (2026.2.2) or newer**, because [older ones](https://developer.android.com/build/releases/about-agp) cannot open this project, and [Git](https://git-scm.com/downloads/win).

1. Get the code. In PowerShell, in the folder where it should go:

   ```powershell
   git clone -b main https://github.com/lithix-src/aetherrmobile
   ```

   Keep `-b main`. Without it you may get an old version.
2. In Android Studio choose **File**, **Open**, and the new folder `aetherrmobile`. Trust the project. The first time it downloads a lot, so wait until the bar at the bottom is done. If it
   offers to install something that is missing, such as the Android 17 platform, accept.
3. Choose your phone in the list at the top, and press **Run** (the green triangle). The app opens on the phone by itself.

**To update:** `git pull` in that folder, then **Run** again. You stay joined.

**To find a mistake:** press **Debug** instead of **Run**, and breakpoints work. The app writes no log of its own, so **Logcat** shows only what Android says about it, and crashes.

**No phone at hand?** The emulator shows the screens. It has made-up cell towers and no Tailscale of its own.

### Without a cable

The phone and the computer have to be in the same Wi-Fi. In **Developer options** turn on **Wireless debugging**. In Android Studio, open the list of devices, choose **Pair Devices Using Wi-Fi**,
and scan its code from **Wireless debugging**, **Pair device with QR code**. Then go on with step 3.

## An APK by cable

`adb` installs it. It comes with Android Studio. Without Android Studio, unpack Google's [platform tools](https://developer.android.com/tools/releases/platform-tools) and use the `adb.exe` in there.
In PowerShell, in the folder with the APK, with the name of your file:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices
& $adb install -r aetherrf-debug.apk
```

The second line has to list your phone with the word `device`. The third ends with `Success`. **AetherRF** is then among your apps.

**To update:** the third line again, with the new file. That works only if [both have the same key](#one-key-for-every-update).

## An APK without a computer

1. Bring the file to the phone, for example with Tailscale's file sharing or a USB stick.
2. Open it in the phone's file manager. Android asks whether that app may install others. Allow it, and install.
3. Take that permission back: **Settings**, **Apps**, **Special app access**, **Install unknown apps**.

Android may refuse, because the maker of this app is not registered with Google. That [began in some countries in 2026 and is planned for all in 2027](https://developer.android.com/developer-verification/guides).
You can [allow such apps](https://support.google.com/android/answer/17588095) under **Developer options**, once, with a wait of 24 hours. Android Studio and the cable have no such limit.

## Is it the right one?

Open **AetherRF**. It asks for the code of your station. The version is in Android's settings, under **Apps**, **AetherRF**, at the bottom. It should be the newest one in the
[changelog](../CHANGELOG.md), with `-debug` behind it unless you signed it yourself as a release.

Now [join your station](USE.md#join). On the station's page, open **Map**, **Sources**, **Add a device**, and scan the code that it shows. A page without **Add a device** is of an [older station](USE.md#with-a-station-that-has-no-add-a-device),
which is best updated first. Android asks for each permission only when the app needs it, and you can say no to all of them.

## One key for every update

Android takes an update only if it has the same key as what is installed. Each computer has a debug key of its own, so an APK from another computer does not install over yours.

- **Always use Android Studio on the same computer**, and there is nothing to do.
- **Or sign each APK that you are given** with [your own key](SIGNING.md#sign-an-apk-that-you-were-given).
- **Or uninstall the old one first.** **Disconnect** first, as [below](#remove-it), and join again afterwards.

A release signed with [your key](SIGNING.md) is an app of its own for Android. It installs beside the debug one, under the same name.

## Remove it

1. In the app, under **Phone**, press **Disconnect from the station**, while the station can be reached. That ends the phone's login there and deletes what it reported.
2. Uninstall it like any app.

Uninstalled it first? Then the login still exists. End it on the station's page, under Settings, Access & agents.

## When it does not work

| You see | Do |
| --- | --- |
| The phone is not in the list, or `adb devices` lists nothing | Try another cable and another USB port. Look at the phone, which may be asking. Windows may need a driver: for a Pixel [Google's](https://developer.android.com/studio/run/win-usb), otherwise [the maker's](https://developer.android.com/studio/run/oem-usb) |
| `unauthorized` | Unlock the phone and allow the computer. If it does not ask, turn USB debugging off and on |
| **USB debugging** is gray, or is turned off again by itself | On a Samsung, Auto Blocker. On a phone from work, its administrator |
| Android Studio says that the project needs a newer version of it | **Help**, **Check for Updates**. It has to be Rabbit 2 (2026.2.2) or newer |
| Android Studio shows version 0.1.0, or `git` refuses to switch because of `gradlew.bat` | You have the old branch. Delete the folder and get the code again, with `-b main` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, or **App not installed** | What is installed has [another key](#one-key-for-every-update) |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | The phone has a newer version. Uninstall it first if you want the old one |
| `INSTALL_FAILED_OLDER_SDK` | The phone has an Android older than 12 |
| `more than one device/emulator` | Close the emulator, or disconnect the other phone |
| The app refuses the code of `task phone:link` | That one is for a browser. Use **Add a device** on the station's page |
| It opens, but does not join | [Join](USE.md#join) and [what the app says](USE.md#what-it-says) |
