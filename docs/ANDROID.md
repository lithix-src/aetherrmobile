# What Android allows

Back to the [README](../README.md). Looked up on 2026-12-30 and 31. Nothing of it was tried on a phone.

| Subject | The limit | What the app does |
| --- | --- | --- |
| Cell towers | They need the exact location, and location turned on. New values are [limited and not guaranteed](https://developer.android.com/reference/android/telephony/TelephonyManager#requestCellInfoUpdate(java.util.concurrent.Executor,%20android.telephony.TelephonyManager.CellInfoCallback)) | Asks every 10 seconds, ignores values older than a minute, and says “could not look” if there is none |
| An error of the radio | Android turns it into an empty list, unless an app asks to be told | Asks to be told, so an error is never “none” |
| 5G | A phone that uses 5G together with 4G may show only the 4G cell | Shows what Android tells. A 5G cell can be missing |
| Two SIM cards | Android refreshes the cells of the usual one | Counts a cell that both see once |
| VPN | Tailscale stays up when the network under it is gone | Looks at the networks under the VPN to know whether there is one |
| Local network | [Android 17 wants a permission](https://developer.android.com/privacy-and-security/local-network-permission) from apps made for it | Is made for Android 16 (`targetSdk` 36), which needs none |
| Developer registration | [Installing by cable stays as it is](https://developer.android.com/developer-verification/guides) | Nothing for now |

For version 0.3, with the screen off: a service with a notification [has to start while the app is in sight](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), and Bluetooth pauses.
