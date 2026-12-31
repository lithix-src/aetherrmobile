# What leaves the phone

Back to the [README](../README.md). Only your own station gets anything. There is no Google service, no statistics and no crash report.

This is a whole report, and the tests send this very text:

<!-- report -->
```json
{
  "found_at": "NOW",
  "place": {"latitude": 51.48, "longitude": 0.0, "accuracy_m": 812},
  "findings": [
    {"kind": "connection", "state": "found", "basis": "measured", "via": "cellular", "delay_ms": 38, "speed_kbps": 24000},
    {"kind": "wifi", "state": "found", "basis": "measured", "count": 14, "level_dbm": -48},
    {"kind": "bluetooth", "state": "found", "basis": "measured", "count": 9, "level_dbm": -62},
    {"kind": "cellular", "state": "found", "basis": "measured", "technology": "4g", "count": 3, "level_dbm": -91},
    {"kind": "cellular", "state": "nothing", "basis": "measured", "technology": "5g"}
  ]
}
```

A phone that could not look says so, and one that had no network says that later:

<!-- report -->
```json
{"found_at": "NOW", "findings": [{"kind": "connection", "state": "nothing", "basis": "device"}, {"kind": "wifi", "state": "nothing", "basis": "measured"},
  {"kind": "bluetooth", "state": "not_looked", "basis": "device"}, {"kind": "cellular", "state": "not_looked", "basis": "device"}]}
```

| | |
| --- | --- |
| Place | Rounded on the phone to a square of 0.01 degrees, about 1 km, before a report is made. The exact place is only in memory. It is not used if it is vaguer than 2 km or older than 2 minutes |
| Cell towers | Counted by technology. Their identity only tells two apart while they are counted, and is then dropped |
| Wi-Fi | A count, and how strong the strongest was. The name of a network, or the address of a sender without a name, only tells two apart while they are counted, and is then dropped. The app joins none |
| Bluetooth | The same, with the address that a device announces. The app connects to none, does not follow one from look to look, and never uses it to find a place |
| Magnetic field | Nothing. The value is only on the screen and, for up to an hour, in memory |
| A sense that is switched off | Nothing, and it is not even measured. What the station already has stays there for up to 7 days |
| Names, numbers and addresses | There is no field for one, in the app and at the station |
| The login | Encrypted with a key in the Android Keystore, in a folder that is never backed up. The phone makes the secret itself, and a station that knows one-time codes gets only its SHA-256 when it joins. If no answer comes, the code and the secret wait encrypted in the same folder, because only both together work again. The owner's login of an older code is only in memory |
| The camera | Only on the first screen, to read the code on the phone itself. No picture is kept |
| Reports that wait | Each in a file of its own, encrypted with the same key, in a folder that is never backed up. They have the square, never the exact place. They are deleted once sent, after 24 hours, and when you turn the phone off |
| The notification | Counts, the strongest level, and the time of the last report. It can be on the lock screen, so it never has a place or the station's address |
| Refresh, listen, watch | The frequency or program that you chose. It goes to your station, as from its own page |
| What you ask | The text goes to your station, which gives it to the model that its owner chose, and keeps the discussion for a limited time. The phone keeps it only in memory |
| The microphone | Only from **Talk** until **Done** or **Cancel**, at most half a minute, and never with the app out of sight. The sound goes to your station, is turned into words there, and is not kept |
| The map | The pieces of the map come from your station, so no map service learns where you look. Of the places that sources reported, the app keeps and shows only this phone's |
| Aircraft and ships | What they broadcast publicly and your station heard. No person, and no phone |
| Logs | The app writes none |
| Screenshots | Blocked while joining, because a code or an owner's login is in the app then |

**Disconnect** ends the phone's login at the station, which then deletes what the phone reported. A station from before one-time codes cannot do that, and the app says so.

A few squares together still tell roughly where you were. At the station only the owner and logins with `locate` see them, for up to 7 days.
