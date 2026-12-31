# Your signing key

Back to the [README](../README.md). Android takes an update only if it is signed with the same key as what is installed. The key is yours. It is
never in this repository, and Claude never sees it. Until you made one, there is only the debug APK.

1. On your computer, with Java installed, make the key. It asks for a password, and you can leave the other questions empty:

   ```sh
   keytool -genkeypair -keystore aetherrf.jks -alias aetherrf -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=AetherRF"
   ```

2. Keep `aetherrf.jks` and the password in a safe place, such as a password manager. If you lose them, you have to uninstall the app and join again.
3. Store it as secrets of the repository, with the [GitHub CLI](https://cli.github.com). The second one asks for the password:

   ```sh
   base64 < aetherrf.jks | gh secret set AETHERRF_KEYSTORE_BASE64 -R lithix-src/aetherrmobile
   gh secret set AETHERRF_KEYSTORE_PASSWORD -R lithix-src/aetherrmobile
   gh secret set AETHERRF_KEY_ALIAS -R lithix-src/aetherrmobile --body aetherrf
   ```

The next run of **check** then also builds `aetherrf.apk`, signed with it. The steps were read in the documents and not tried.
