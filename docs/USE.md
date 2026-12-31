# Use the app

Back to the [README](../README.md).

## Join

1. Turn Tailscale on, on the phone and on the station's computer. The app takes only the [address of Tailscale](https://github.com/lithix-src/aethrf/blob/main/docs/PHONE.md#tailscale), or another with a certificate that Android knows.
   The station's direct port has a certificate of its own, and is not supported yet.
2. On the station's computer, run `task phone:link`. In the app, scan the code. Or copy the link to the phone and press **Paste the link instead**. The app then removes it from the clipboard.
3. Check the address, name the phone, and press **Join**.
4. Allow the exact location, for cell towers and Wi-Fi, and nearby devices, for Bluetooth. You can say no to each. Then press **Take part**. Or only look.

The code is an owner's login, so whoever has it controls the station. The app makes a login for the phone that may only read, see places and
report (`observe`, `locate`, `report`), checks it, keeps it encrypted, and then ends the owner's. If ending it fails, the app says **Still valid**
until it worked.

## What it says

| It says | It means |
| --- | --- |
| Looked, and found none | Android answered, and there was no cell tower, network or device that this phone could hear |
| Could not look | Nobody knows. The reason stands below, such as a permission or airplane mode |
| Switched off, under Phone | You turned this sense off. Nobody looked |
| The phone is not sure of this value | Its magnetic sensor has to find its bearings. Move the phone in the shape of an 8 |
| No network | The phone itself has none. That is reported later, with the time and square of then |
| The station does not answer | The phone has a network. Nobody knows the reason, so it is not reported as a dead spot |
| As it was at 14:05. It is not live | The station could not be reached since then |
| Made up: the station simulates | The station runs in simulation. Nothing it shows was received |
| The station has not looked | No scan in the last 24 hours. Not the same as nothing there |

A “tower” is a cell: one mast can carry several. The level is the strongest one, in dBm, and −70 is stronger than −110.

**Wi-Fi** counts networks by name, so a home with three senders of one name is one network, and so are two neighbors who use the same name. Each hidden
network counts by itself. **Bluetooth** counts devices that announce themselves within 6 seconds. Many do not, such as headphones that are in use, so the count is
not how many are there, and less how many people. A person can carry several, or none. The phone looks for both once a minute, and sooner in another square.

**Magnetic field** is the strength in all directions together, in microtesla. The Earth alone has about 25 to 65, and steel, a car or a speaker nearby changes it.
It is only shown. The station gets nothing of it.

## With the screen off

While the phone takes part, it goes on when you lock it or open another app. A notification says so. Under **Phone**, **Go on with the screen off** turns that off, and it then pauses when you leave the app.

| How often | It reports | Good to know |
| --- | --- | --- |
| Sparing | About every 15 minutes | The station calls a phone quiet after 10 minutes, so it often looks quiet there |
| Usual | About every 5 minutes | |
| Often | About every 2 minutes | Needs the most battery |

It also reports sooner, after you moved to another square or the network changed. Android may be late, above all when the phone lies still for long: then expect 9 minutes or more.

- **Bluetooth** is counted only while the screen is on, and **the magnetic field** is read only while you look at the app.
- **Without a network** reports wait on the phone, encrypted, for up to 24 hours. They have the time and square of then.
- **After a restart**, after an update, or if Android ended the app, a notification says that it stopped. Tap it to go on. Without the permission for notifications you do not see that.
- **It stops by itself?** In Android's settings for the app, under **Battery**, choose **Unrestricted**. Some makers have a list of their own of apps that may go on.
- **Battery:** nobody has measured it yet. Android shows it under **Battery**, by app.

## Turn it off

- **One sense:** under **Phone**, each of cell towers, Wi-Fi, Bluetooth and the magnetic field has a switch of its own, which stays as you left it. Connection and place go on.
- **The switch** on top, or **Stop** in the notification, stops the sensors and the reports at once. Reports that still waited are deleted. What was reported stays at the station for up to 7 days.
- **Delete what this phone reported** removes that at once, and turns the phone off.
- **Disconnect** makes the phone forget the station. The station's owner ends the login under Settings, Access & agents. The app cannot do that itself.
- **Lost the phone?** Revoke its login `phone-app-…` at the station.
