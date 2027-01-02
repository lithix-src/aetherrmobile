# AetherRF for Android

The companion app of an [AetherRF station](https://github.com/lithix-src/aethrf). It shows what your station receives and what your phone senses, uses the
station's radio when you press a button, and makes the phone one of the station's [sources](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md). Both only receive. The app never finds, names or follows a person or their device.

## Contents

On this page: [What works](#what-works) · [Pictures](#pictures) · [Install](#install) · [License](#license)

| Read | For | In it |
| --- | --- | --- |
| **[Index](docs/INDEX.md)** | Finding one thing | [By task](docs/INDEX.md#start-here) · [by subject, with code and tests](docs/INDEX.md#by-subject) · [every section](docs/INDEX.md#by-document) |
| **[Install](docs/INSTALL.md)** | Putting it on your phone for the first time, updating and removing it | [Choose a way](docs/INSTALL.md#choose-a-way) · [one key for every update](docs/INSTALL.md#one-key-for-every-update) · [when it does not work](docs/INSTALL.md#when-it-does-not-work) |
| **[Use](docs/USE.md)** | Joining, and what the screens say | [Join](docs/USE.md#join) · [the screens](docs/USE.md#the-screens) · [what it says](docs/USE.md#what-it-says) · [when your station asks](docs/USE.md#when-your-station-asks) · [with the screen off](docs/USE.md#with-the-screen-off) · [turn it off](docs/USE.md#turn-it-off) |
| **[How a sign-in is confirmed](docs/SIGN_IN.md)** | What the code, the login, the certificate and root prove | [From a code to a login](docs/SIGN_IN.md#from-a-code-to-a-login) · [the certificate](docs/SIGN_IN.md#the-stations-certificate) · [root](docs/SIGN_IN.md#root-a-second-proof) · [what comes next](docs/SIGN_IN.md#what-comes-next) |
| **[Privacy](docs/PRIVACY.md)** | What leaves the phone, and what never does | [A whole report](docs/PRIVACY.md#a-whole-report) · [what stays on the phone](docs/PRIVACY.md#what-stays-on-the-phone) · [what the station keeps](docs/PRIVACY.md#what-the-station-keeps) |
| **[Signing](docs/SIGNING.md)** | Your signing key, which updates need | [Make the key](docs/SIGNING.md#make-the-key) · [sign an APK](docs/SIGNING.md#sign-an-apk-that-you-were-given) |
| **[Android](docs/ANDROID.md)** | What Android allows, and where it was looked up | [Sensing](docs/ANDROID.md#what-the-phone-may-sense) · [the network](docs/ANDROID.md#the-network-and-installing) · [with the screen off](docs/ANDROID.md#with-the-screen-off) |
| **[Develop](docs/DEVELOP.md)** | Building, testing and changing it | [Build and test](docs/DEVELOP.md#build-and-test) · [the documents](docs/DEVELOP.md#the-documents) · [rules](docs/DEVELOP.md#rules) |
| **[Branches and releases](docs/RELEASES.md)** | How a change becomes a version | [Branches](docs/RELEASES.md#branches) · [versions](docs/RELEASES.md#versions) · [publish one](docs/RELEASES.md#publish-one) |
| **[Proposed API changes](docs/API_PROPOSALS.md)** | Changes that the station would need. None was made | [The magnetic field](docs/API_PROPOSALS.md#1-a-kind-for-the-magnetic-field) |
| **[Changelog](CHANGELOG.md)** | What changed in each version | |

## What works

| | State |
| --- | --- |
| Join your station with a code that works once, over Tailscale or the station's own port. **Disconnect** ends the login again | **Built.** Tested against the station's own test program. One phone with Android 17 has joined a real station |
| **Now**: what arrives at the station, what is new there, the strongest signals, what this phone senses, and how things are | **Built**, tested in the same way |
| **Signals**: every signal the station detected, and what it read from messages | **Built**, tested in the same way |
| **Map**: aircraft and ships that the station heard, where this phone had a network or none, and where you are. Also where the station is, once it says so | **Built**, tested in the same way |
| **Refresh** the station, **listen** to radio and **watch** television on the phone | **Built**, tested with made-up sound and video. **Nobody heard or saw anything on a phone yet** |
| [**Type a frequency or channel**](docs/USE.md#listen-and-watch) that is not in the list, and see whether the station, this phone or another device found it | **Built**, tested in the same way, **not yet** on a phone |
| **Ask** the station's agent, by typing or talking | **Built**, tested with a scripted model. No real microphone or voice was used |
| Report cell towers, how many Wi-Fi networks and Bluetooth devices, connection and place. One switch turns all of it off | **Built**, tested in the same way. No real cell tower, network or device was ever counted |
| The magnetic field, only on the phone's own screen, because the [station cannot take it yet](docs/API_PROPOSALS.md) | **Built**, tested in the same way. No real sensor was ever read |
| A switch for each of cell towers, Wi-Fi, Bluetooth and the magnetic field | **Built**, tested in the same way |
| Go on with the screen off, with a notification. Reports wait encrypted on the phone while there is no network | **Built**, tested with a made-up Android, **not yet** on a phone. Nobody measured the battery it takes |
| [**When your station asks**](docs/USE.md#when-your-station-asks): look again, open a screen, or say what you receive. Off until you turn it on. An owner can also ask the phone to do less | **Built**, tested against a test program of the station's branch. **No station of its `main` can ask yet**, and no phone was tried |
| [**Find a lost phone**](docs/USE.md#find-a-lost-phone): after unlocking root, the station gets its exact place and lets it ring. Off until you turn it on | **Built**, tested in the same way. **No phone was found or rang yet** |
| [Unlock root](docs/SIGN_IN.md#root-a-second-proof) with your fingerprint, for what only an owner may do | Planned. The station has its side |
| Strength over days | Planned |

It needs Android 12 or newer, and a station of `main` from 2026-12-31 or newer. One-time codes need a station with **Add a device**, and an older one is [joined as before](docs/USE.md#with-a-station-that-has-no-add-a-device). Phones that joined with an older version of the app [join again once](docs/USE.md#join) to refresh, listen, watch and ask.

## Pictures

| | | |
| :---: | :---: | :---: |
| <img src="docs/screens/now.png" width="240" alt="What is here now"><br>Now | <img src="docs/screens/signals.png" width="240" alt="Every detected signal"><br>Signals | <img src="docs/screens/map.png" width="240" alt="The map"><br>Map |
| <img src="docs/screens/listen.png" width="240" alt="Listening to radio"><br>Listen and watch | <img src="docs/screens/ask.png" width="240" alt="Asking the agent"><br>Ask | <img src="docs/screens/phone.png" width="240" alt="What the phone senses"><br>Phone |
| <img src="docs/screens/confirm.png" width="240" alt="Joining a station"><br>Joining a station | <img src="docs/screens/report-only.png" width="240" alt="A phone that only reports"><br>A login that only reports | <img src="docs/screens/off.png" width="240" alt="Switched off"><br>Switched off |

Everything in these pictures is made up: the station, its address, the levels and the places.

## Install

Open `main` in Android Studio, connect the phone, and press **Run**. [Install](docs/INSTALL.md) has every step, also with an APK file, and what to do when it does not work.

## License

[AGPL 3.0](LICENSE), as the station. The typefaces have [their own](docs/fonts/inter.LICENSE.txt): the SIL Open Font License, also for
[JetBrains Mono](docs/fonts/jetbrains-mono.LICENSE.txt) and [Space Grotesk](docs/fonts/space-grotesk.LICENSE.txt). Television is played with [Media3](https://github.com/androidx/media) (Apache 2.0). The map comes from your station,
and is made from [Natural Earth](https://www.naturalearthdata.com/), which is in the public domain.
