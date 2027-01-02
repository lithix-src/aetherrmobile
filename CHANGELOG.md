# Changelog

Back to the [README](README.md) and the [index](docs/INDEX.md).

## 0.6.0-beta.1, not released yet

- **Listen and watch** has a field for [any other broadcast](docs/USE.md#listen-and-watch): type a frequency such as 98.5, or a television channel such as 25. What cannot be played is said before the station is asked.
- It shows television, FM or weather radio as a grid of numbers in their order, with everything that the station lists and not only the first 8. A big city's television fits on one screen.
- The player stays on top while you go through the grid, and appears with the first press. Where the picture will be, it says what it waits for, or why there is none.
- **Who found them** says what the station and other devices found. A broadcast that only another device found is in the grid too.
- Below it stands what this phone and other devices count: cell towers, Wi-Fi and Bluetooth. There is nothing to play in those.
- The **Map** shows [where you are](docs/USE.md#where-you-are), how exactly the phone knows it, and a button that centers on you. The map sends the exact place nowhere.
- Buoys, beacons and stations on land are drawn and named as what they are on the **Map**, and no longer as ships.
- The **Map** is read only while you look at it. What failed out of sight no longer stands there as “the station does not answer” when you come back, and a map that could not be read is tried again after 5 seconds.
- The **Map** also shows where the station is, how far away and in which direction, once the station says so. No station can yet.
- Your station can ask this phone [to look again, to show you something, or what you receive](docs/USE.md#when-your-station-asks). Everything is off until you turn it on under **Phone**, and a card or a notification asks you first.
- The phone tells a station that lists its devices [its version, what it senses and how often](docs/PRIVACY.md#what-the-phone-says-about-itself), and [does less](docs/USE.md#when-it-asks-for-less) when an owner asks for that.
- [Find a lost phone](docs/USE.md#find-a-lost-phone): with **Can be found**, whoever unlocks root at your station gets its exact place for up to 30 minutes in each search and can let it ring. The phone shows it and you can end it. At 10 percent battery it sends its exact place once. Off until you turn it on.
- Ending a search holds: every other one is refused until you [allow it again](docs/USE.md#find-a-lost-phone), and a card says so. The last place with a low battery still comes.
- **Stop** and **End the search** in a notification ask for the screen lock first. **Stop ringing** does not.
- The phone tells its exact place, and looks again without a tap, only while its station says that it trusts this phone.
- What the app says after **Delete what this phone reported**, and when **Can be found** is turned off, names the exact place that an older station may still keep.
- Joining refuses a login that could manage the station, and ends it.
- If the owner's login of an older code could not be ended, the app says so until it ended, also after it was closed.
- From Android 13 on, the list of recent apps shows no picture of the app. Before that it shows none of the map, and screenshots of the map do not work.
- An answer of the station that is not as it should be, or has no end, is an answer that the app does not know. It does not end the app.
- [Install](docs/INSTALL.md#for-every-day) says how to use a release signed with your own key for every day, and leaves the debug build for trying things. Changing from one to the other means joining again once.
- For who builds it: a newer wrapper of Gradle, which checks what it downloads, kotlinx.serialization 1.13.0, and each action of the workflow is named by its commit.
- **Who found them** goes back 7 days, if the station says itself who found a broadcast. No station of its `main` can do any of these four yet, and the app goes on without.

Not tried: this version on a real phone, a station that says where it is, and how much battery **Answer at once** takes. Finding a real phone, with its screen off, in battery saver or by its ringing.

## 0.5.0-beta.1, 2026-12-31

- [Joins](docs/USE.md#join) with a code that works once, from **Add a device** on the station's page. The phone makes its own secret, and the station gets only its SHA-256.
- Reaches the station over its own encrypted port too, without Tailscale, and takes only the certificate that the code names.
- Takes each of the station's three choices, and shows only what the login may do. A login that only reports has **Now** and **Phone**.
- [**Disconnect**](docs/USE.md#turn-it-off) ends the phone's login at the station, which deletes what the phone reported. If there is no answer, you decide.
- Waits as long as the station says when it gets too many reports, and keeps them.
- Says so when something else answers at the station's address, instead of “no answer”.
- Phones that joined before go on as they are. The codes of `task phone:link` of an older station still work.

Not tried: a real phone, and a station of someone's home network. The certificate was checked against the station's own test program, on one computer.

## 0.4.0, never released

- The screens of the station's new interface: **Now** with what is here and what is new, **Signals** with every detected signal, and a **Map**.
- **Refresh** has the station look at everything once, and shows how far it is.
- [**Listen and watch**](docs/USE.md#the-screens): FM, weather radio and television play on the phone. You can choose a program, pause, and record at the station. It ends when you leave the app.
- **Ask** the station's agent, by typing or talking. What it writes is marked as no evidence, and figures that are in none of its sources are marked too.
- The login of the phone may now also use the radio and ask. **Phones that joined before have to join again once** for that. Everything else goes on without it.
- The spectrum no longer shows a check of all frequencies as one band.
- Asks for the microphone, only when you press **Talk**.

Not tried: a real phone. So nobody has yet heard sound, seen television, or used the microphone, and it is not known how far the picture is behind.

## 0.3.0, never released

- [Goes on with the screen off](docs/USE.md#with-the-screen-off), or while you use another app, with a notification that says what it counted and has **Stop**. This is on by default, and has a switch under **Phone**.
- [Reports that wait](docs/PRIVACY.md#what-stays-on-the-phone) for a network are kept encrypted on the phone for up to 24 hours, also when the app ends. Turning the phone off deletes them.
- A choice of how often it reports: about every 15, 5 or 2 minutes.
- Says in a notification that it stopped after a restart of the phone or an update of the app. One tap goes on.
- A phone that changes from Wi-Fi to mobile data is no longer reported as one without a network for that moment.
- Says “could not look” when Android does not let the app look out of sight. Android answers with an empty list then, which would have read as “none”.
- Asks for one more permission, to show notifications. It never asks for the location “all the time”.

Not tried: a real phone. So nobody knows yet how much battery it takes, how punctual it is, and whether the maker of a phone stops it.

## 0.2.0, never released

- [Counts](docs/USE.md#what-the-counts-mean) Wi-Fi networks and Bluetooth devices, shows how strong the strongest is, and reports both. No name and no address is shown, kept or sent.
- Says why it could not look: not allowed, turned off, refused by Android, or the screen was off. That is never “none”.
- Asks for one more permission, “Nearby devices”, only to count Bluetooth devices.
- Shows the strength of the magnetic field, and its range in the last hour while the app is open. It is not reported, because the station [cannot take it yet](docs/API_PROPOSALS.md#1-a-kind-for-the-magnetic-field).
- A switch for each sense, under **Phone**. What is off is neither measured nor reported.

Not tried: a real phone, so no real network or device was ever counted, and no real magnetic sensor read.

## 0.1.0, never released

- Joins a station with the code from `task phone:link`. The app makes a small login for the phone and ends the owner's login of the code.
- The live screen: cell towers by technology with the strongest level, the connection to the station, whether the place is known, and the newest look of the station.
- Reports cell towers, connection and place every 5 minutes while the app is open, and sooner after a move or a change of network.
- One switch for on and off. What the phone reported can be deleted at the station.

Not tried: a real phone, a real camera, real cell towers, Tailscale, and a station with a HackRF.
