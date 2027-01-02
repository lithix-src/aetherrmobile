# What leaves the phone

Back to the [README](../README.md) and the [index](INDEX.md). Only your own station gets anything. There is no Google service, no statistics and no crash report.

## Contents

- [A whole report](#a-whole-report)
- [What the phone says about itself](#what-the-phone-says-about-itself)
- [When it joins](#when-it-joins)
- [The exact place](#the-exact-place)
- [What the phone measures](#what-the-phone-measures)
- [What stays on the phone](#what-stays-on-the-phone)
- [What you use at the station](#what-you-use-at-the-station)
- [What the station keeps](#what-the-station-keeps)
- [See also](#see-also)

## A whole report

This is one, and the tests send this very text:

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

How a report gets there: [other sources](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md) of the station.

## What the phone says about itself

A station that lists its devices gets this too, once a minute while the app is open, and otherwise with each check:

```json
{"kind": "app", "version": "0.6.0", "pace_seconds": 300, "paused": false,
  "senses": [{"sense": "connection", "state": "on"}, {"sense": "cellular", "state": "on"}, {"sense": "wifi", "state": "off"}, {"sense": "bluetooth", "state": "cannot"}, {"sense": "place", "state": "on"}, {"sense": "signal", "state": "on"}],
  "offers": [{"offer": "look", "how": "tap"}, {"offer": "ask", "how": "tap"}]}
```

It has no model, number or Android version. `offers` is what you [allow the station to ask for](USE.md#when-your-station-asks), and is only sent to one that can ask. `cannot` says that Android does not let it look now, and not why.

| What it asks | What the station gets |
| --- | --- |
| To look again | A report as above, and when the phone looked. Or one word for why it could not, such as `screen_off` or `no_permission` |
| What you receive | `yes`, `no` or `unsure`. The first two also as a report: the frequency, found or not, that a person said it, and the square |
| Where it is, for root | [The exact place](#the-exact-place), or one word for why there is none. That it rang, or that you ended the search |
| To show something | That you pressed **Open**, or **Not now** |

## When it joins

The name that you gave the phone, such as “My phone”, goes to your station, which shows it beside what the phone reported. Choose one that says no more than you like.

## The exact place

It leaves the phone in two cases, both only if you turned on [**Can be found**](USE.md#find-a-lost-phone) and the station says that it trusts this phone. Everywhere else a place is rounded.

| When | What your station gets |
| --- | --- |
| Somebody who unlocked root looks for the phone | The place, how exact it is, when it was measured and how full the battery is, about once a minute for up to 30 minutes in each search. The phone shows it all the time, and you can end it. Then it refuses every other search until you allow it again |
| The battery falls to 10 percent | The same, once, without anybody asking. The station keeps it for up to 24 hours, for root only. The phone says that it did, and when |

The station forgets it when you turn **Can be found** off, delete what the phone reported, or disconnect. An older one forgets it only after 24 hours or when you disconnect, and the app says so.

The phone keeps only the times at which it sent one last, encrypted with the login. A place that arrives after the search ended is thrown away.

## What the phone measures

| | What leaves the phone |
| --- | --- |
| Place | Rounded on the phone to a square of 0.01 degrees, about 1 km, before a report is made. The exact place is only in memory, except [when the phone is looked for](#the-exact-place). It is not used if it is vaguer than 2 km or older than 2 minutes |
| Cell towers | Counted by technology. Their identity only tells two apart while they are counted, and is then dropped |
| Wi-Fi | A count, and how strong the strongest was. The name of a network, or the address of a sender without a name, only tells two apart while they are counted, and is then dropped. The app joins none |
| Bluetooth | The same, with the address that a device announces. The app connects to none, does not follow one from look to look, and never uses it to find a place |
| Magnetic field | Nothing, because the station [cannot take it yet](API_PROPOSALS.md#1-a-kind-for-the-magnetic-field). The value is only on the screen and, for up to an hour, in memory |
| A sense that is [switched off](USE.md#turn-it-off) | Nothing, and it is not even measured. What the station already has stays there for up to 7 days |
| Names, numbers and addresses | There is no field for one, in the app and at the station |

## What stays on the phone

| | |
| --- | --- |
| The login | Encrypted with a key in the Android Keystore, in a folder that is never backed up. The phone makes the secret itself, and a station that knows one-time codes gets only its SHA-256 when it joins. If no answer comes, the code and the secret wait encrypted in the same folder, because only both together work again. The owner's login of an older code is only in memory. If it could not be ended, its name is kept, to remind you |
| The camera | Only [to join](USE.md#join), on the first screen, to read the code on the phone itself. No picture is kept |
| Reports that [wait](USE.md#with-the-screen-off) | Each in a file of its own, encrypted with the same key, in a folder that is never backed up. They have the square, never the exact place. They are deleted once sent, and when you turn the phone off. What is older than 24 hours is deleted too, by the running app. So if Android or a restart ended it, they wait until you open it again |
| The notification | Counts, the strongest level, and the time of the last report. Another one says [what your station asks](USE.md#when-your-station-asks), such as a frequency, or that somebody looks for the phone. They can be on the lock screen, so none has a place or the station's address |
| Logs | The app writes none |
| Screenshots | Blocked while joining, because a code or an owner's login is in the app then. From Android 13 on, the list of recent apps gets no picture of the app. Before that it gets none of the map, which also cannot be captured then |

## What you use at the station

| | |
| --- | --- |
| Refresh, listen, watch | The frequency or program that you chose. It goes to your station, as from its own page |
| What you ask | The text goes to your station, which gives it to the model that its owner chose, and keeps the discussion for a limited time. The phone keeps it only in memory |
| The microphone | Only from **Talk** until **Done** or **Cancel**, at most half a minute, and never with the app out of sight. The sound goes to your station, is turned into words there, and is not kept |
| The map | The pieces of the map come from your station, so no map service learns where you look. Of the places that sources reported, the app keeps and shows only this phone's |
| [Who found what](USE.md#listen-and-watch) | The names, counts and frequencies that your station has from its other sources. The app shows no place of theirs, and keeps none |
| Where you are on the map | Nothing. The [exact place](USE.md#where-you-are) is asked for only while the map is open, and is only in memory. The station says where it is, and the phone works out the distance |
| Aircraft and ships | What they broadcast publicly and your station heard. No person, and no phone |

## What the station keeps

[**Disconnect**](USE.md#turn-it-off) ends the phone's login at the station, which then deletes what the phone reported. A station from before one-time codes cannot do that, and the app says so.

A few squares together still tell roughly where you were. At the station only the owner and logins with `locate` see them, for up to 7 days.

## See also

- [Turn it off](USE.md#turn-it-off): one sense, everything, or the login.
- [What Android allows](ANDROID.md): which permission each count needs, and why some looks fail.
- [Rules](DEVELOP.md#rules): what a change may never add.
- At the station: [what it does with what a phone reports](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md#what-it-does-with-your-data).
