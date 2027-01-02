# Use the app

Back to the [README](../README.md) and the [index](INDEX.md).

New here? [Install](INSTALL.md) it first.

## Contents

- [Join](#join)
  - [With a station that has no “Add a device”](#with-a-station-that-has-no-add-a-device)
- [The screens](#the-screens)
  - [Listen and watch](#listen-and-watch)
- [Where you are](#where-you-are)
- [What it says](#what-it-says)
  - [What the counts mean](#what-the-counts-mean)
- [When your station asks](#when-your-station-asks)
  - [Find a lost phone](#find-a-lost-phone)
  - [When it asks for less](#when-it-asks-for-less)
- [With the screen off](#with-the-screen-off)
- [Turn it off](#turn-it-off)
- [See also](#see-also)

## Join

1. On the station's page, as an owner, open **Map**, **Sources**, **Add a device**. Name the phone and choose what it may do. The page then shows a code.
2. In the app, scan the code within 15 minutes. Or copy the link to the phone and press **Paste the link instead**. The app then removes it from the clipboard.
3. Check the address, name the phone, and press **Join**.
4. Allow the exact location, for cell towers and Wi-Fi, and nearby devices, for Bluetooth. [Android asks for them](ANDROID.md#what-the-phone-may-sense), and you can say no to each. Then press **Take part**. Or do not.

| Choice at the station | What the app then has |
| --- | --- |
| **Report only** | **Now** with what this phone senses, and **Phone**. Nothing of the station |
| **Report and view** | Also what the station receives, **Signals** and the **Map** |
| **Report, view and control** | Also **Refresh**, **Listen**, **Watch** and **Ask** |

- **The code works once.** The phone makes a secret of its own, and the station gets only its SHA-256. If the answer gets lost, press **Join** again, also later or after the app was closed. The same phone gets the same login.
- **“Somebody used this code before this phone”?** If that was not you, revoke this login at the station at once, under Settings, Access & agents. Then make a new code.
- **Which address?** With [Tailscale](https://github.com/lithix-src/aethrf/blob/main/docs/PHONE.md#tailscale), turn it on, on the phone and on the station's computer. The code for the station's own port works only in the same network, such as your Wi-Fi at home.
  It names the station's own certificate, and the app takes no other. If the station makes [a new one](SIGN_IN.md#the-stations-certificate), for example for a new address, join again.
- **To change what a phone may do**, disconnect it and join again with another code.
- **What makes this safe** is in [How a sign-in is confirmed](SIGN_IN.md).

### With a station that has no “Add a device”

Its owner's codes still work. Run `task phone:link` on the station's computer, with Tailscale on both, and scan the code. That code is an owner's login, so whoever has it controls the station.
The app makes a login for the phone that may read, see places and report (`observe`, `locate`, `report`), use the radio and ask (`submit`, `cancel`, `live`, `discuss`), and never change a setting, a schedule or a login. If the
station has no recipe for listening or television yet, the app adds one, as the station's own page does. It then checks the new login, keeps it encrypted, and ends the owner's. If ending it fails, the app says **Still valid** until it worked. Once the app was closed it cannot end it any more, so end it on the station's page, and say so in the app.

A newer station prints a one-time code for a browser with that command, which the app refuses. Use **Add a device**, or `task phone:app` for a login that reports and views. What `task phone:app` prints today is the login
itself and no one-time code, so clear the window after scanning.

**Joined with a version before 0.4?** That login only looks and reports. To refresh, listen, watch and ask, disconnect and join again.

## The screens

| Screen | Has |
| --- | --- |
| **Now** | What arrives at the station, what is new there, the strongest signals, what this phone senses, and how things are. **Refresh** has the station look at everything once |
| **Signals** | Every signal of the last 24 hours that the station lists, strongest first. [**Listen and watch**](#listen-and-watch) has the broadcasts that arrive, and a field for any other |
| **Map** | Aircraft, ships, and buoys and stations on land at the last place they sent, squares where this phone had a network or none, and [where you are](#where-you-are). Looking at it never uses the radio |
| **Ask** | The station's agent. Only if the station has a [model](https://github.com/lithix-src/aethrf/blob/main/docs/MODELS.md) |
| **Phone** | What this phone senses and [sends](PRIVACY.md), and its login |

- **Listening and watching hold the station's radio.** Its other scans wait. It ends with **Stop**, when you leave the app or lock the phone, and at the station's limit. Only public broadcasts can be played.
- **Record** keeps sound or video at the station, not on the phone.
- **The agent** reads what the station recorded. It starts scans itself only if you turn that on for your questions. If you ask it to play something, it plays on this phone.
- **Talk** opens the microphone until you press **Done**, at most half a minute. The station turns the sound into words, if speech is turned on there.
- **A button is missing?** This phone's login may not do it, or the station cannot. **Phone** lists what the login may do.

### Listen and watch

It is under **Signals**, if this phone's login may use the radio. Choose **TV**, **FM** or **Weather**, and press a number. The player opens on top at once and stays there while you look for another one. Where the picture will be, it says what it
waits for, or why there is none. On a phone that lies on its side, the player scrolls with the rest.

A **dimmed** number was not in the station's newest look, and can still work. One with a small **phone** was found only by another device, so the station may play nothing there. For what is in no list, use the field:

| You type | You get |
| --- | --- |
| `98.5` or `98,5` | The FM station there. They go from 87.5 to 107.9 MHz, in steps of 0.1 |
| `162.55` | Weather radio. Its seven channels go from 162.4 to 162.55 MHz, in steps of 0.025 |
| `25` | The television channel with this number on the air, 2 to 36. A television often shows another number |
| `539` | The television channel that this frequency in MHz is in |
| `9.1` | The program that a television shows under this number. Only if the station received it in the last 7 days |

Everything else is refused, because it may be private. A broadcast that is not in the list may be only static where the station is.

**Who found them** says how many the station found, which ones it missed, and what each other device that [reported](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md) the same frequency says in the last 24 hours, or in the last 7 days if the station itself lists it. “Did not find it” and “has not looked” are two different answers.

**Found, with nothing to play** has what this phone counts now, and what others counted in the last 24 hours. Mobile networks, Wi-Fi and Bluetooth are private, and [no app can use a phone's own FM or television receiver](ANDROID.md#sound-television-and-the-microphone).
So this phone adds counts, and no stations.

## Where you are

On the **Map**, the green point is this phone. A circle around it says how far off it may be, once you are near enough to see it. The pin button centers the map on you, and **Show all** goes back to everything.

- **Below the map** stands how far away the station is and in which direction, in a straight line. If both are nearer to each other than their places are exact, it gives no direction.
- **The station needs a place for that.** Someone has to tell it, on its own page. Until then the app says that nobody did, and an older station “does not say where it is itself”.
- **If the phone does not take part**, nothing asks where it is until you press **Show where I am**. That ends when you leave the map, and nothing is reported.
- **[Your exact place](PRIVACY.md#what-you-use-at-the-station)** is not sent from here. The app works out the distance itself.

## What it says

| It says | It means |
| --- | --- |
| Looked, and found none | Android answered, and there was no cell tower, network or device that this phone could hear |
| Could not look | Nobody knows. The reason stands below, such as a permission or airplane mode |
| Switched off, under Phone | You turned this sense off. Nobody looked |
| The phone is not sure of this value | Its magnetic sensor has to find its bearings. Move the phone in the shape of an 8 |
| Nobody looked, or – | The station has not looked for this lately. Not the same as none |
| Probably only static | The station hears no broadcast on this frequency |
| Written by a model, no evidence | A model can be wrong. What the station recorded is the evidence |
| Paused, because your station asked | An owner [asked this phone](#when-it-asks-for-less) to report nothing for now |
| No network | The phone itself has none. That is reported later, with the time and square of then |
| Not your station | Something else answered at the address, with another certificate. You may be in another network. Nothing was sent to it |
| The station does not answer | The phone has a network. Nobody knows the reason, so it is not reported as a dead spot |
| As it was at 14:05. It is not live | The station could not be reached since then |
| Made up: the station simulates | The station runs in simulation. Nothing it shows was received |
| The station has not looked | No scan in the last 24 hours. Not the same as nothing there |

### What the counts mean

A “tower” is a cell: one mast can carry several. The level is the strongest one, in dBm, and −70 is stronger than −110.

**Wi-Fi** counts networks by name, so a home with three senders of one name is one network, and so are two neighbors who use the same name. Each hidden
network counts by itself. **Bluetooth** counts devices that announce themselves within 6 seconds. Many do not, such as headphones that are in use, so the count is
not how many are there, and less how many people. A person can carry several, or none. The phone looks for both once a minute, and sooner in another square.

**Magnetic field** is the strength in all directions together, in microtesla. The Earth alone has about 25 to 65, and steel, a car or a speaker nearby changes it.
It is only shown. The station gets nothing of it, because it [cannot take it yet](API_PROPOSALS.md#1-a-kind-for-the-magnetic-field).

## When your station asks

An owner of your station, or its agent while it answers them, can ask this phone for something. **Everything is off** until you turn it on under **Phone**, **When your station asks**. It works only while the phone takes part.

| You turn on | Then |
| --- | --- |
| **Look again**, after a tap | A card asks you. Press **Look now**, and the phone looks and reports |
| **Look again**, by itself | The phone does it without a tap, once an owner said at the station that it trusts this phone. Until then, and when that ends, a card asks you |
| **Show me something** | A card offers to open **Now**, **Signals**, the **Map** or **Ask**. Nothing opens by itself, and nothing plays |
| **Ask me what I receive** | A card asks whether a broadcast comes in where you are. **Yes** and **No** go to the station with your square of about 1 km, and **Not sure** without one |
| **Can be found** | Whoever unlocks root at your station can [find this phone](#find-a-lost-phone) and let it ring |
| **Answer at once** | The phone also waits for this with the screen off. That needs more battery, and nobody measured how much |

- **The card** stands above the tabs on every screen, and says whether an owner or the agent asks. **Not now** says no.
- **With the screen off** the phone hears of it with its next check, as often as it [reports](#with-the-screen-off), and a notification tells you. It goes when it is too late for an answer. Without notifications the station learns that nobody would see it.
- **What this app never does:** open a screen or turn a sense on by itself. It rings and tells its exact place only for a search that you allowed.
- **“Your station cannot ask yet”?** It is from before this. Everything else works.

### Find a lost phone

Turn on **Can be found** before you lose it. It is off until then. It also needs notifications, and an owner who said at the station that it trusts this phone.

- **Who can look:** only somebody who [unlocked root](https://github.com/lithix-src/aethrf/blob/main/docs/ROOT.md) at your station. The agent cannot.
- **What they get:** the exact place, about once a minute, for up to 30 minutes after the first one of each search. It is [the only time that it leaves the phone](PRIVACY.md#the-exact-place).
- **Ringing:** as loud as an alarm can be, also when the phone is silent, for up to 2 minutes. Then the volume is as before.
- **It is never secret.** A notification stands there all the time, and a card on every screen. Both have **Stop ringing** and **End the search**. On a locked phone, ending it in the notification asks for the screen lock first, so that nobody who only holds the phone can do it.
- **Ending a search holds.** The phone refuses every other one until you press **Allow searches again** on **Now** or **Phone**, or turn **Can be found** off and on. So if it was you who found the phone, press **Stop ringing** instead.
- **When the battery falls to 10 percent,** the phone sends its exact place once, also after somebody ended a search. A notification and **Now** say so, with the time.
- **It starts late with the screen off:** with the next check, so after about 5 minutes with **Usual**. **Answer at once** is quicker.
- **Turning it off** ends a search, and the station forgets the exact place. An older station keeps the place for up to 24 hours, or until you **Disconnect**.
- **It cannot be found** while it is off or without a network, after a restart until you tap its notification, with location turned off, or with the switch on top off. Battery saver [can prevent it too](ANDROID.md#with-the-screen-off).

### When it asks for less

An owner can also ask this phone to pause, to report less often, or to leave something out. The app does so, says it on **Now** and **Phone**, and goes on as you had it once they take that back. Your own switches stay as they are, and of
both the smaller one counts: an owner cannot turn on what you turned off. While it is paused, the phone still tells the station every few minutes that it is there.

## With the screen off

While the phone takes part, it goes on when you lock it or open another app. A notification says so. Under **Phone**, **Go on with the screen off** turns that off, and it then pauses when you leave the app.

| How often | It reports | Good to know |
| --- | --- | --- |
| Sparing | About every 15 minutes | The station calls a phone quiet after 10 minutes, so it often looks quiet there |
| Usual | About every 5 minutes | |
| Often | About every 2 minutes | Needs the most battery |

It also reports sooner, after you moved to another square or the network changed. Android [may be late](ANDROID.md#with-the-screen-off), above all when the phone lies still for long: then expect 9 minutes or more.

- **Bluetooth** is counted only while the screen is on, and **the magnetic field** is read only while you look at the app.
- **Without a network** reports [wait on the phone](PRIVACY.md#what-stays-on-the-phone), encrypted, for up to 24 hours. They have the time and square of then.
- **After a restart**, after an update, or if Android ended the app, a notification says that it stopped. Tap it to go on. Without the permission for notifications you do not see that.
- **It stops by itself?** In Android's settings for the app, under **Battery**, choose **Unrestricted**. Some makers have a list of their own of apps that may go on.
- **Battery:** nobody has measured it yet. Android shows it under **Battery**, by app.

## Turn it off

- **One sense:** under **Phone**, each of cell towers, Wi-Fi, Bluetooth and the magnetic field has a switch of its own, which stays as you left it. Connection and place go on.
- **The switch** on top, or **Stop** in the notification, stops the sensors and the reports at once. On a locked phone, the notification asks for the screen lock first. Reports that still waited are deleted. What was reported [stays at the station](PRIVACY.md#what-the-station-keeps) for up to 7 days.
- **Delete what this phone reported** removes that at once, and turns the phone off. An older station may keep [the exact place](PRIVACY.md#the-exact-place) of a search for up to 24 hours. The app says so if one was sent.
- **Disconnect** has the station end the login of this phone and delete what it reported. Then the phone forgets the station. If the station does not answer, you can try again, stay connected, or forget it anyway. Then the login
  stays valid until its owner ends it under Settings, Access & agents. The same holds for a station from before one-time codes.
- **Lost the phone?** First [look for it](#find-a-lost-phone), if you allowed that. If it is gone, revoke its login at the station, under Settings, Access & agents. **Phone** shows its name.

## See also

- [How a sign-in is confirmed](SIGN_IN.md): what the code, the login and the certificate prove.
- [Install](INSTALL.md): updating, another computer, and [removing it](INSTALL.md#remove-it).
- [What leaves the phone](PRIVACY.md): a whole report, word for word.
- [What Android allows](ANDROID.md): why the app says “could not look”.
- [Changelog](../CHANGELOG.md): what is new, and what nobody tried yet.
- At the station: [its page](https://github.com/lithix-src/aethrf/blob/main/docs/ON_THE_PAGE.md), [its map](https://github.com/lithix-src/aethrf/blob/main/docs/MAP.md), [its agent](https://github.com/lithix-src/aethrf/blob/main/docs/DISCUSS.md) and [talking](https://github.com/lithix-src/aethrf/blob/main/docs/VOICE.md).
