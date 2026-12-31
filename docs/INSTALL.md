# Install

Back to the [README](../README.md). No app store is needed. Choose one of three ways. None was tried on a real phone yet.

| Way | Good for |
| --- | --- |
| [Android Studio](#with-android-studio) | Debugging: it builds the app, installs it, and shows what it does |
| [A cable and `adb`](#by-cable) | An APK that someone else built |
| [The APK itself](#without-a-computer) | A phone without a cable |

## Allow the computer

For the first two ways, once: on the phone, open **Settings**, **About phone**, and tap **Build number** seven times. Then turn on **USB debugging**
under **Developer options**, connect a cable that carries data, and allow the computer on the phone's screen. Turn it off again when you do not need it.

## With Android Studio

1. **File**, **New**, **Project from Version Control**, with the address of this repository. Wait until it has loaded. It offers what is missing, such as the Android 17 platform.
2. Choose your phone at the top, and press **Run**.
3. Breakpoints work with **Debug**. The app writes no log of its own, so **Logcat** shows only what Android says about it, and crashes.

The emulator works too, for the screens. It has made-up cell towers and no Tailscale of its own.

## By cable

`adb` comes with Android Studio, or with Google's [platform tools](https://developer.android.com/tools/releases/platform-tools). In PowerShell:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install aetherrf-debug.apk
```

## Without a computer

Bring the APK to the phone, for example with Tailscale's file sharing, and open it. Android asks whether that app may install others. Allow it, install, and take the permission
back. In Brazil, Indonesia, Singapore and Thailand, and from 2027 elsewhere, [Android wants the maker of such an app to be registered](https://developer.android.com/developer-verification/guides).
Android Studio and the cable stay free of that.

## The debug APK and the signed one

`aetherrf-debug.apk` is for trying it out. Each computer signs it with a key of its own, so uninstall one before you install one from another computer.
`aetherrf.apk` is signed with [your key](SIGNING.md), can be updated, and installs beside the other.

To update without uninstalling and joining again, every APK needs the same key. Two ways, both with a key that never leaves your computer:

- **Android Studio.** Press **Run** on the branch or on `main`. It always signs with the key of your computer.
- **Sign what you were given** with [your own key](SIGNING.md#sign-an-apk-that-you-were-given), before you install it.

The first time, uninstall what is there, because it still has another key.

Then open the app and [join your station](USE.md#join).

| You see | Do |
| --- | --- |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The installed one has another key. Uninstall it first. You then join again |
| `INSTALL_FAILED_OLDER_SDK` | The phone has an Android older than 12 |
| `no devices/unauthorized` | Unlock the phone and allow the computer. Some cables only charge |
