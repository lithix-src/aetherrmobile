# Install by cable

Back to the [README](../README.md). You need the phone, a USB cable for data, and a computer with `adb`, which is in Google's
[platform tools](https://developer.android.com/tools/releases/platform-tools).

1. Download the APK: on GitHub, open **Actions**, the newest green run of **check**, and at the bottom the artifact **apk**. Unpack it.
   - `aetherrf.apk` is signed with your key. It is there once you [made one](SIGNING.md).
   - `aetherrf-debug.apk` is for trying it out. Each one has another key, so uninstall the last one first. It is called the same and installs beside the signed one.
2. On the phone, open **Settings**, **About phone**, and tap **Build number** seven times. Then turn on **USB debugging** under **Developer options**.
3. Connect the cable, and allow the computer on the phone's screen.
4. On the computer:

   ```sh
   adb install aetherrf-debug.apk
   ```

5. Turn **USB debugging** off again.

Then open the app and [join your station](USE.md#join). To remove it: `adb uninstall io.github.lithix_src.aetherrf.debug`, or without `.debug` for the signed one.

| You see | Do |
| --- | --- |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The installed one has another key. Uninstall it first. You then join again |
| `INSTALL_FAILED_OLDER_SDK` | The phone has an Android older than 12 |
| `no devices/unauthorized` | Unlock the phone and allow the computer. Some cables only charge |
