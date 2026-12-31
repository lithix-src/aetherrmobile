# AetherRF for Android

The companion app of an [AetherRF station](https://github.com/lithix-src/aethrf). It shows what your station receives and what your phone senses, uses the
station's radio when you press a button, and makes the phone one of the station's [sources](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md). Both only receive. The app never finds, names or follows a person or their device.

| | State |
| --- | --- |
| Join your station with a code that works once, over Tailscale or the station's own port. **Disconnect** ends the login again | **Built.** Tested against the station's own test program, **not yet** with a real phone or Tailscale |
| **Now**: what arrives at the station, what is new there, the strongest signals, what this phone senses, and how things are | **Built**, tested in the same way |
| **Signals**: every signal the station detected, and what it read from messages | **Built**, tested in the same way |
| **Map**: aircraft and ships that the station heard, and where this phone had a network or none | **Built**, tested in the same way |
| **Refresh** the station, **listen** to radio and **watch** television on the phone | **Built**, tested with made-up sound and video. **Nobody heard or saw anything on a phone yet** |
| **Ask** the station's agent, by typing or talking | **Built**, tested with a scripted model. No real microphone or voice was used |
| Report cell towers, how many Wi-Fi networks and Bluetooth devices, connection and place. One switch turns all of it off | **Built**, tested in the same way. No real cell tower, network or device was ever counted |
| The magnetic field, only on the phone's own screen, because the [station cannot take it yet](docs/API_PROPOSALS.md) | **Built**, tested in the same way. No real sensor was ever read |
| A switch for each of cell towers, Wi-Fi, Bluetooth and the magnetic field | **Built**, tested in the same way |
| Go on with the screen off, with a notification. Reports wait encrypted on the phone while there is no network | **Built**, tested with a made-up Android, **not yet** on a phone. Nobody measured the battery it takes |
| Strength over days | Planned |

It needs Android 12 or newer, and a station of `main` from 2026-12-31 or newer. One-time codes need a station with **Add a device**, and an older one is [joined as before](docs/USE.md#with-a-station-that-has-no-add-a-device). Phones that joined with an older version of the app [join again once](docs/USE.md#join) to refresh, listen, watch and ask.

| | | |
| :---: | :---: | :---: |
| <img src="docs/screens/now.png" width="240" alt="What is here now"><br>Now | <img src="docs/screens/signals.png" width="240" alt="Every detected signal"><br>Signals | <img src="docs/screens/map.png" width="240" alt="The map"><br>Map |
| <img src="docs/screens/listen.png" width="240" alt="Listening to radio"><br>Listen and watch | <img src="docs/screens/ask.png" width="240" alt="Asking the agent"><br>Ask | <img src="docs/screens/phone.png" width="240" alt="What the phone senses"><br>Phone |
| <img src="docs/screens/confirm.png" width="240" alt="Joining a station"><br>Joining a station | <img src="docs/screens/report-only.png" width="240" alt="A phone that only reports"><br>A login that only reports | <img src="docs/screens/off.png" width="240" alt="Switched off"><br>Switched off |

Everything in these pictures is made up: the station, its address, the levels and the places.

## Install

Open `main` in Android Studio, connect the phone, and press **Run**. [Install](docs/INSTALL.md) has every step, also with an APK file, and what to do when it does not work.

## Documents

Looking for one thing? The [index](docs/INDEX.md) has every section, and every subject with its code and tests.

| For | Read |
| --- | --- |
| Putting it on your phone for the first time, updating and removing it | [Install](docs/INSTALL.md) |
| What the screens say, and what to do when it does not work | [Use](docs/USE.md) |
| What leaves the phone, and what never does | [Privacy](docs/PRIVACY.md) |
| Your signing key, which updates need | [Signing](docs/SIGNING.md) |
| What Android allows, and where it was looked up | [Android](docs/ANDROID.md) |
| Building, testing and changing it | [Develop](docs/DEVELOP.md) |
| Changes that the station would need. None was made | [Proposed API changes](docs/API_PROPOSALS.md) |
| Branches, versions and their tags | [Branches and releases](docs/RELEASES.md) |
| What changed in each version | [Changelog](CHANGELOG.md) |

License: [AGPL 3.0](LICENSE), as the station. The typefaces have [their own](docs/fonts/inter.LICENSE.txt): the SIL Open Font License, also for
[JetBrains Mono](docs/fonts/jetbrains-mono.LICENSE.txt) and [Space Grotesk](docs/fonts/space-grotesk.LICENSE.txt). Television is played with [Media3](https://github.com/androidx/media) (Apache 2.0). The map comes from your station,
and is made from [Natural Earth](https://www.naturalearthdata.com/), which is in the public domain.
