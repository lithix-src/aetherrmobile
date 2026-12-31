# AetherRF for Android

The companion app of an [AetherRF station](https://github.com/lithix-src/aethrf). It shows what your phone senses now and what your station
receives, and makes the phone one of the station's [sources](https://github.com/lithix-src/aethrf/blob/claude/project-thread-rz55pj/docs/MESH.md). It only receives. It never finds, names or follows a person or their device.

| | State |
| --- | --- |
| Join your station with the code from `task phone:link`, or its link | **Built.** Tested against the station's own test program, **not yet** with a real phone or Tailscale |
| The live screen: cell towers, Wi-Fi, Bluetooth, connection, place, and what the station receives | **Built**, tested in the same way |
| Report cell towers, how many Wi-Fi networks and Bluetooth devices, connection and place. One switch turns all of it off | **Built**, tested in the same way. No real cell tower, network or device was ever counted |
| The magnetic field, only on the phone's own screen, because the [station cannot take it yet](docs/API_PROPOSALS.md) | **Built**, tested in the same way. No real sensor was ever read |
| A switch for each of cell towers, Wi-Fi, Bluetooth and the magnetic field | **Built**, tested in the same way |
| Go on with the screen off, with a notification. Reports wait encrypted on the phone while there is no network | **Built**, tested with a made-up Android, **not yet** on a phone. Nobody measured the battery it takes |
| The map of findings and dead spots, and strength over days | Planned as version 0.4 |

It needs Android 12 or newer, and a station that has the mesh, which is on the branch `claude/project-thread-rz55pj` today.

<img src="docs/screens/4-now.png" width="200" alt="The live screen"> <img src="docs/screens/6-phone.png" width="200" alt="What the phone senses"> <img src="docs/screens/7-off.png" width="200" alt="Switched off"> <img src="docs/screens/2-confirm.png" width="200" alt="Joining a station">

Everything in these pictures is made up: the station, its address, the levels and the place.

## Documents

| For | Read |
| --- | --- |
| Putting it on your phone, with Android Studio, by cable or without | [Install](docs/INSTALL.md) |
| What the screens say, and what to do when it does not work | [Use](docs/USE.md) |
| What leaves the phone, and what never does | [Privacy](docs/PRIVACY.md) |
| Your signing key, which updates need | [Signing](docs/SIGNING.md) |
| What Android allows, and where it was looked up | [Android](docs/ANDROID.md) |
| Building, testing and changing it | [Develop](docs/DEVELOP.md) |
| Changes that the station would need. None was made | [Proposed API changes](docs/API_PROPOSALS.md) |
| What changed in each version | [Changelog](CHANGELOG.md) |

License: [AGPL 3.0](LICENSE), as the station. The typefaces have [their own](docs/fonts/inter.LICENSE.txt): the SIL Open Font License, also for
[JetBrains Mono](docs/fonts/jetbrains-mono.LICENSE.txt) and [Space Grotesk](docs/fonts/space-grotesk.LICENSE.txt).
