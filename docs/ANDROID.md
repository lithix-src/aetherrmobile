# What Android allows

Back to the [README](../README.md) and the [index](INDEX.md). Looked up on 2026-12-30 and 31. Nothing of it was tried on a phone.
What each “could not look” is on the screen: [what the app says](USE.md#what-it-says).

## Contents

- [What the phone may sense](#what-the-phone-may-sense)
- [The network and installing](#the-network-and-installing)
- [Sound, television and the microphone](#sound-television-and-the-microphone)
- [With the screen off](#with-the-screen-off)
- [See also](#see-also)

## What the phone may sense

| Subject | The limit | What the app does |
| --- | --- | --- |
| Cell towers | They need the exact location, and location turned on. New values are [limited and not guaranteed](https://developer.android.com/reference/android/telephony/TelephonyManager#requestCellInfoUpdate(java.util.concurrent.Executor,%20android.telephony.TelephonyManager.CellInfoCallback)) | Asks every 10 seconds, ignores values older than a minute, and says “could not look” if there is none |
| An error of the radio | Android turns it into an empty list, unless an app asks to be told | Asks to be told, so an error is never “none” |
| 5G | A phone that uses 5G together with 4G may show only the 4G cell | Shows what Android tells. A 5G cell can be missing |
| Two SIM cards | Android refreshes the cells of the usual one | Counts a cell that both see once |
| Wi-Fi | It needs the exact location, and location turned on. An app in front [may look 4 times in 2 minutes](https://developer.android.com/develop/connectivity/wifi/wifi-scan). After a look that failed, Android still gives the old list | Looks once a minute, and at most every 30 seconds after a move to another square. Never uses the old list: refused or failed is “could not look” |
| Bluetooth | It needs [“Nearby devices”](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions). The app says that it never finds a place with it, and Android then leaves some beacons out | Counts what is left, so the count can be a little low. It needs no location for that |
| Looking for Bluetooth too often | From the sixth start in 30 seconds on, there are [no results and no error](https://punchthrough.com/ble-scan-returns-no-results-on-android/) | Counts its own starts, and then says “could not look” |
| Bluetooth with the screen off | A search for all devices [pauses](https://github.com/LineageOS/android_packages_modules_Bluetooth/blob/lineage-22.2/android/app/src/com/android/bluetooth/le_scan/ScanManager.java) | Says “could not look” |
| Older Bluetooth devices | Only a search that can disturb headphones finds those without Bluetooth Low Energy | Does not count them |
| Magnetic field | [No permission](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview) at this pace. The phone rates its own values, and steel, cars and speakers change them | Reads for at most 2 seconds with each look, takes the middle value, and says if the phone does not trust it |

## The network and installing

| Subject | The limit | What the app does |
| --- | --- | --- |
| VPN | Tailscale stays up when the network under it is gone | Looks at the networks under the VPN to know whether there is one |
| Local network | [Android 17 wants a permission](https://developer.android.com/privacy-and-security/local-network-permission) from apps made for it | Is made for Android 16 (`targetSdk` 36), which needs none |
| The station's own certificate | Android trusts none that a station made itself, and an app may [bring a check of its own](https://developer.android.com/privacy-and-security/security-ssl) | Takes exactly the certificate whose SHA-256 is in the [code](SIGN_IN.md#the-stations-certificate), and no other. Everywhere else Android checks as usual |
| Developer registration | [Installing by cable stays as it is](https://developer.android.com/developer-verification/guides). Without one, Android [may make you wait](INSTALL.md#an-apk-without-a-computer) | Nothing for now |

## Sound, television and the microphone

| Subject | The limit | What the app does |
| --- | --- | --- |
| Television | The station sends pieces of MP4 with H.264 and AAC, which every phone can play | Plays them with [Media3](https://developer.android.com/jetpack/androidx/releases/media3) 1.11.2, about 2 seconds behind, and catches up if it falls back |
| FM and television of the phone itself | Android's [radio](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/core/java/android/hardware/radio/RadioManager.java) and tuner classes are for system apps. Their [permissions](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/core/res/AndroidManifest.xml), `ACCESS_BROADCAST_RADIO` and `ACCESS_TV_TUNER`, cannot be given to others | Plays only what the station receives |
| Sound of radio | Plain samples | Plays them directly. If the network is too slow, there is a gap |
| Calls and other apps | Android tells an app to [be silent](https://developer.android.com/media/optimize/audio-focus) | Pauses, also when headphones are unplugged. It does not go on by itself |
| Microphone | It needs a [permission](https://developer.android.com/training/permissions/requesting), and an app out of sight gets only silence | Asks at the first **Talk**. Leaving the app ends it, and nothing is sent |

## With the screen off

| Subject | The limit | What the app does |
| --- | --- | --- |
| Going on out of sight | It needs a [service of the kind “location”](https://developer.android.com/develop/background-work/services/fgs/service-types) with a notification, which [has to start while the app is in sight](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) | Starts it as soon as you take part. So the location “while using the app” is enough, and it never asks for “all the time” |
| After a restart, or if Android ends the app | The same | Says so in a notification, and goes on after one tap |
| Cell towers without that service | Android gives [an empty list and no error](https://github.com/LineageOS/android_packages_services_Telephony/blob/lineage-22.2/src/com/android/phone/PhoneInterfaceManager.java) | Asks Android before and after each look whether the location may be used now. If not, “could not look” |
| Waking up | A phone that lies still for long wakes an app [at most about every 9 minutes](https://developer.android.com/training/monitoring-device-state/doze-standby), and otherwise Android may be some minutes late | Says “about every 5 minutes”. Wakes earlier when Android tells of another network or square |
| Network and staying awake in that deep sleep | The documentation says that both are blocked. [Android's](https://github.com/LineageOS/android_frameworks_base/blob/lineage-22.2/core/java/android/net/NetworkPolicyManager.java) [source](https://github.com/LineageOS/android_frameworks_base/blob/lineage-22.2/services/core/java/com/android/server/power/PowerManagerService.java) lets an app with such a service through | Relies on the source. If it is wrong on a phone, reports wait and are sent later |
| Wi-Fi in that deep sleep | No looks at all | Says “could not look” |
| Waiting for what the station asks | An app out of sight has no way to be reached without a Google service, unless it keeps a connection open | Asks with each check. With [**Answer at once**](USE.md#when-your-station-asks) it keeps one open, and each is over after a minute. How quick that is in deep sleep is not known |
| Finding the phone | With [battery saver](https://developer.android.com/reference/android/os/PowerManager#getLocationPowerSaveMode()) Android can turn location off while the screen is off. Indoors there may be only a vague place | Waits up to 30 seconds. Then it says `battery_saver` or `try_later`, and tries again a minute later |
| Ringing | An alarm has a volume of its own, and “do not disturb” can forbid alarms | Turns that volume up and back again. If Android forbids it, the phone rings as loud as it is set, or not at all |
| Changing the network | For a moment there is none | Waits up to 10 seconds for the next one before it says “no network” |
| Notifications | From Android 13 on they need a permission, and can be swiped away | Goes on without. The next change shows it again |
| Makers of phones | Some [stop apps on their own](https://dontkillmyapp.com/) | Cannot prevent it. [What you can do](USE.md#with-the-screen-off) |

The links to source code go to a copy of Android 15, and a phone's maker can differ.

## See also

- [With the screen off](USE.md#with-the-screen-off): the same limits, as the person with the phone meets them.
- [What the phone measures](PRIVACY.md#what-the-phone-measures): what is left of each value when it is sent.
- [By subject](INDEX.md#by-subject): the code and the tests behind each limit.
