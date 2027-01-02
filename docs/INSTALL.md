# Install

Back to the [README](../README.md) and the [index](INDEX.md). From a new phone to an app that opens, on a Windows PC. macOS and Linux differ only where it says PowerShell.
The app is in no app store, and there is no download on GitHub yet.

## Contents

- [Choose a way](#choose-a-way)
- [What you need](#what-you-need)
- [Prepare the phone](#prepare-the-phone)
- [Prepare the computer](#prepare-the-computer)
- [With Android Studio](#with-android-studio)
  - [Without a cable](#without-a-cable)
- [Build the package, and install it with adb](#build-the-package-and-install-it-with-adb)
- [For every day](#for-every-day)
- [An APK that you were given](#an-apk-that-you-were-given)
- [An APK without a computer](#an-apk-without-a-computer)
- [Is it the right one?](#is-it-the-right-one)
- [One key for every update](#one-key-for-every-update)
- [Remove it](#remove-it)
- [When it does not work](#when-it-does-not-work)
- [See also](#see-also)

## Choose a way

**Tried on 2026-12-31:** built on Windows with **Run** in Android Studio, installed on a phone with Android 17, and joined to a station. The commands and an APK without a computer were **not tried** there. Those steps come from Android's and Samsung's own pages, looked up on 2026-12-31, and from building the app on Linux.

**From start to finish:** [prepare the phone](#prepare-the-phone), [prepare the computer](#prepare-the-computer), and then choose one way.

| Way | Choose it if |
| --- | --- |
| [Press **Run**](#with-android-studio) | You want the fewest steps, and to see what goes wrong. It is a debug app, so change to [a release](#for-every-day) once you carry it with you. Android Studio builds the app and installs it. **The best one to begin with** |
| [Build the package, and install it with `adb`](#build-the-package-and-install-it-with-adb) | You want the APK file itself, or prefer commands |
| [An APK that someone gave you, by cable](#an-apk-that-you-were-given) | You do not want to build anything. It needs no Android Studio |
| [The APK on the phone](#an-apk-without-a-computer) | You have an APK file and no cable. Android may make you wait a day |

## What you need

- A phone or tablet with **Android 12 or newer**. It is under **Settings**, **About phone**.
- A cable that carries data. Some only charge. [Wi-Fi](#without-a-cable) works too.
- To use the app afterwards: a station that the phone can reach, as [Join](USE.md#join) says. Installing needs none.

## Prepare the phone

Once, for every way but the last:

1. Open **Settings**, **About phone**, and tap **Build number** seven times, until it says that you are a developer. On a Samsung it is one step deeper, under **Software information**.
2. Go back to **Settings**, open **Developer options** (often under **System**), and turn on **USB debugging**.
3. **Samsung only:** if **Settings**, **Security and privacy**, [**Auto Blocker**](https://www.samsung.com/us/support/answer/ANS10003636/) is on, turn it off. It blocks commands over the cable, and apps from outside of a store.
4. Connect the cable and unlock the phone. It asks **Allow USB debugging?** Allow it.

When you are done with installing, turn USB debugging off, and Auto Blocker on again. The app does not need either.

## Prepare the computer

Once, for the two ways that build the app. The first time downloads a lot.

1. Install [Git](https://git-scm.com/downloads/win) and [Android Studio](https://developer.android.com/studio). It has to be **Rabbit 2 (2026.2.2) or newer**, because
   [older ones](https://developer.android.com/build/releases/about-agp) cannot open this project. Start it once, and let its assistant install what it suggests. That includes `adb`, and the Java that the build needs.
2. Get the code. In PowerShell, in the folder where it should go:

   ```powershell
   git clone https://github.com/lithix-src/aetherrmobile
   ```

   That is `main`, the newest state, and so is every later `git pull`. For a fixed version instead: [run a certain version](RELEASES.md#run-a-certain-version).
3. In Android Studio choose **File**, **Open**, and the new folder `aetherrmobile`. Trust the project. Wait until the bar at the bottom is done. If it offers to install something that is
   missing, such as the Android 17 platform, accept, and also its license. Do this for the commands too: it notes in the project where Android's tools are.

## With Android Studio

Choose your phone in the list at the top, and press **Run** (the green triangle). The app opens on the phone by itself.

**To update:** `git pull` in that folder, then **Run** again. You stay joined.

**To find a mistake:** press **Debug** instead of **Run**, and breakpoints work. The app writes no log of its own, so **Logcat** shows only what Android says about it, and crashes.

**No phone at hand?** The emulator shows the screens. It has made-up cell towers and no Tailscale of its own.

### Without a cable

The phone and the computer have to be in the same Wi-Fi. In **Developer options** turn on **Wireless debugging**. In Android Studio, open the list of devices, choose **Pair Devices Using Wi-Fi**,
and scan its code from **Wireless debugging**, **Pair device with QR code**. Then press **Run**. `adb` in PowerShell sees the phone too.

## Build the package, and install it with adb

The package is one file, an APK. Do [Prepare the computer](#prepare-the-computer) first. Then in PowerShell, in the folder `aetherrmobile`, in one window:

1. Say where the tools are. This holds until you close the window:

   ```powershell
   $env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr"
   $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
   Test-Path "$env:JAVA_HOME\bin\java.exe", "$env:ANDROID_HOME\platform-tools\adb.exe"
   ```

   It has to say `True` twice. If the first is `False`, Android Studio is in another folder: use the `jbr` folder in there. If the second is, look in Android Studio under **Settings**,
   **Languages & Frameworks**, **Android SDK**, which shows the folder on top.
2. Build the package. The first time takes some minutes:

   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```

   It ends with `BUILD SUCCESSFUL`. The package is `app\build\outputs\apk\debug\app-debug.apk`.
3. Connect the phone, and look whether `adb` sees it:

   ```powershell
   $adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
   & $adb devices
   ```

   Your phone has to be in the list, with the word `device` behind it.
4. Install the package:

   ```powershell
   & $adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```

   It ends with `Success`, and **AetherRF** is among your apps. `-r` replaces an older one and keeps its data.

**Without step 2 and commands:** in Android Studio, [**Build**, **Generate Bundle(s) / APK(s)**, **Generate APK(s)**](https://developer.android.com/build/build-for-release) makes the same file in the same folder.

**In one go:** `.\gradlew.bat :app:installDebug` builds and installs, in place of the steps 2 to 4.

**To update:** `git pull`, and then the steps 1 to 4 again. You stay joined.

This is the debug package, which is right for trying it and for finding mistakes. [For every day](#for-every-day) use a release.

## For every day

**Run** and the steps above install a debug app. Whoever can use `adb` on the phone may look into such an app, also at its login. That is what it is for. On the phone that you carry, install a release that is signed with your own key:

1. [Make the key](SIGNING.md#make-the-key), once.
2. [Build a release and sign it](SIGNING.md#build-a-release), or [sign one that you were given](SIGNING.md#sign-an-apk-that-you-were-given), and install it.
3. The release is an app of its own beside the debug one. In the debug app press **Disconnect from the station**, uninstall it, and [join](USE.md#join) with the release. That is needed once: later releases install over the last one.
4. Turn **USB debugging** off in the phone's developer options. Turn it on only to install.

A debug APK that you sign again with your key is still a debug app.

## An APK that you were given

`adb` installs it. Without Android Studio, unpack Google's [platform tools](https://developer.android.com/tools/releases/platform-tools) and use the `adb.exe` in there in place of the first line. In PowerShell, in the folder with the APK, with the name of your file:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices
& $adb install -r aetherrf-debug.apk
```

The second line has to list your phone with the word `device`. The third ends with `Success`.

**To update:** the third line again, with the new file. That works only if [both have the same key](#one-key-for-every-update).

## An APK without a computer

1. Bring the file to the phone, for example with Tailscale's file sharing or a USB stick.
2. Open it in the phone's file manager. Android asks whether that app may install others. Allow it, and install.
3. Take that permission back: **Settings**, **Apps**, **Special app access**, **Install unknown apps**.

Android may refuse, because the maker of this app is not registered with Google. That [began in some countries in 2026 and is planned for all in 2027](https://developer.android.com/developer-verification/guides).
You can [allow such apps](https://support.google.com/android/answer/17588095) under **Developer options**, once, with a wait of 24 hours. Android Studio and the cable have no such limit.

## Is it the right one?

Open **AetherRF**. It asks for the code of your station. The version is in Android's settings, under **Apps**, **AetherRF**, at the bottom. It should be the newest one in the
[changelog](../CHANGELOG.md), with `-debug` behind it unless you signed it yourself as a release: for example `0.5.0-beta.1-debug`.

Now [join your station](USE.md#join). On the station's page, open **Map**, **Sources**, **Add a device**, and scan the code that it shows. A page without **Add a device** is of an [older station](USE.md#with-a-station-that-has-no-add-a-device),
which is best updated first. Android asks for each permission only when the app needs it, and you can say no to all of them.

## One key for every update

Android takes an update only if it has the same key as what is installed. Each computer has a debug key of its own, so an APK from another computer does not install over yours.

- **Always build on the same computer**, and there is nothing to do. **Run** and `gradlew` use the same key.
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
| `JAVA_HOME is not set`, or Gradle needs a newer JVM, such as 17 | The window uses no Java, or an old one of another program. Do step 1 of [the build](#build-the-package-and-install-it-with-adb) again in this window |
| `SDK location not found` | The same step, or open the project in Android Studio once |
| `licences have not been accepted` | Open the project in Android Studio. Under **Settings**, **Languages & Frameworks**, **Android SDK**, install the packages that the message names, and accept the license |
| Android Studio says that the project needs a newer version of it | **Help**, **Check for Updates**. It has to be Rabbit 2 (2026.2.2) or newer |
| Android Studio shows version 0.1.0, or `git` refuses to switch because of `gradlew.bat` | You have the old branch. Delete the folder and [get the code again](#prepare-the-computer) |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, or **App not installed** | What is installed has [another key](#one-key-for-every-update) |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | The phone has a newer version. Uninstall it first if you want the old one |
| `INSTALL_FAILED_OLDER_SDK` | The phone has an Android older than 12 |
| `more than one device/emulator` | Close the emulator, or disconnect the other phone. `& $adb -d install …` takes the one at the cable |
| The app refuses the code of `task phone:link` | That one is for a browser. Use **Add a device** on the station's page |
| It opens, but does not join | [Join](USE.md#join) and [what the app says](USE.md#what-it-says) |

## See also

- [Use the app](USE.md): joining, the screens, and turning it off.
- [Your signing key](SIGNING.md): for APKs from another computer, and releases.
- [What Android allows](ANDROID.md#the-network-and-installing): what is known about apps from outside of a store.
- [Develop](DEVELOP.md#build-and-test): the tests, if you want to change the app.
