# Changelog

Back to the [README](README.md).

## 0.2.0, not released yet

- Counts Wi-Fi networks and Bluetooth devices, shows how strong the strongest is, and reports both. No name and no address is shown, kept or sent.
- Says why it could not look: not allowed, turned off, refused by Android, or the screen was off. That is never “none”.
- Asks for one more permission, “Nearby devices”, only to count Bluetooth devices.
- Shows the strength of the magnetic field, and its range in the last hour while the app is open. It is not reported, because the station cannot take it yet.
- A switch for each sense, under **Phone**. What is off is neither measured nor reported.

Not tried: a real phone, so no real network or device was ever counted, and no real magnetic sensor read.

## 0.1.0, not released yet

- Joins a station with the code from `task phone:link`. The app makes a small login for the phone and ends the owner's login of the code.
- The live screen: cell towers by technology with the strongest level, the connection to the station, whether the place is known, and the newest look of the station.
- Reports cell towers, connection and place every 5 minutes while the app is open, and sooner after a move or a change of network.
- One switch for on and off. What the phone reported can be deleted at the station.

Not tried: a real phone, a real camera, real cell towers, Tailscale, and a station with a HackRF.
