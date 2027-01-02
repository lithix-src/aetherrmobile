# Your signing key

Back to the [README](../README.md) and the [index](INDEX.md). Android takes an update only if it is signed with the same key as what is installed. The key is yours. It is
never in this repository, and Claude never sees it. Until you made one, there is only the [debug APK](INSTALL.md#build-the-package-and-install-it-with-adb).

## Contents

- [Make the key](#make-the-key)
- [Build a release](#build-a-release)
- [Sign an APK that you were given](#sign-an-apk-that-you-were-given)
- [Let GitHub sign](#let-github-sign)
- [See also](#see-also)

## Make the key

In PowerShell on Windows, `keytool` comes with Android Studio. It asks for a password:

```powershell
& "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -keystore aetherrf.jks -alias aetherrf -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=AetherRF"
```

Or in Android Studio: **Build**, **Generate Signed App Bundle or APK**, **APK**, **Create new**. That also builds the signed APK at the end, if you choose **release**.

Keep `aetherrf.jks` and the password in a safe place outside of this folder, such as a password manager. If you lose them, you have to uninstall the app and join again.

## Build a release

In PowerShell, in the folder `aetherrmobile`, with `JAVA_HOME` and `ANDROID_HOME` [as for the debug package](INSTALL.md#build-the-package-and-install-it-with-adb). The path is where you keep the key:

```powershell
$env:AETHERRF_KEYSTORE = "C:\path\to\aetherrf.jks"
$env:AETHERRF_KEY_ALIAS = "aetherrf"
$env:AETHERRF_KEYSTORE_PASSWORD = [Net.NetworkCredential]::new("", (Read-Host "Password" -AsSecureString)).Password
.\gradlew.bat --no-daemon :app:assembleRelease
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r app\build\outputs\apk\release\app-release.apk
```

Close the window afterwards, and the password is gone from it. Without these three the build still works, and makes `app-release-unsigned.apk`, which Android does not install until it is [signed](#sign-an-apk-that-you-were-given). None of this was tried on Windows.

## Sign an APK that you were given

This replaces the key of whoever built it with yours. So each new one installs over the last one, and you stay joined. In PowerShell, in the folder
with `aetherrf.jks` and the APK. It asks for the password:

```powershell
$tools = (Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" | Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1).FullName
& "$tools\apksigner.bat" sign --ks aetherrf.jks --out aetherrf-mine.apk aetherrf-release-unsigned.apk
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r aetherrf-mine.apk
```

For [every day](INSTALL.md#for-every-day) it has to be a release. A debug APK stays one, whoever signs it. Use the name of your file.

`apksigner` was tried on Linux with a throwaway key. The lines above were not tried on Windows.

## Let GitHub sign

Only if the repository's workflow should build signed APKs. In PowerShell, with the [GitHub CLI](https://cli.github.com). The second line asks for the password:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\aetherrf.jks")) | gh secret set AETHERRF_KEYSTORE_BASE64 -R lithix-src/aetherrmobile
gh secret set AETHERRF_KEYSTORE_PASSWORD -R lithix-src/aetherrmobile
gh secret set AETHERRF_KEY_ALIAS -R lithix-src/aetherrmobile --body aetherrf
```

The next run of [**check**](../.github/workflows/check.yml) then also builds `aetherrf.apk`. None of the steps with GitHub was tried.

## See also

- [One key for every update](INSTALL.md#one-key-for-every-update): when you need a key at all.
- [Remove it](INSTALL.md#remove-it): what to do first when the key changes.
- [Publish one](RELEASES.md#publish-one): the steps of a release, before and after signing.
