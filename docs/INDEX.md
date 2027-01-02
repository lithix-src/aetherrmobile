# Index

Back to the [README](../README.md). Every document with every section, and every subject with its code and tests. For people and for agents.

Each document opens with its contents, and ends with **See also**, which leads to the ones beside it. [How this stays complete](DEVELOP.md#the-documents).

## Contents

- [Start here](#start-here): you want to do something, or have a question
- [By subject](#by-subject): you have a subject or a file, and look for what belongs to it
- [By document](#by-document): everything that there is
  - [Install](#install)
  - [Use](#use)
  - [How a sign-in is confirmed](#how-a-sign-in-is-confirmed)
  - [Privacy](#privacy)
  - [Signing](#signing)
  - [Branches and releases](#branches-and-releases)
  - [Android](#android)
  - [Develop](#develop)
  - [Proposed API changes](#proposed-api-changes)
  - [Beside these](#beside-these)
- [The station's documents](#the-stations-documents): the ones that the app depends on

## Start here

| You want to | Read | Then |
| --- | --- | --- |
| Get the app on your phone | [Install](INSTALL.md) | [Join](USE.md#join) |
| Know what a screen or a message means | [What it says](USE.md#what-it-says) | [What Android allows](ANDROID.md) |
| Repair something | [Installing](INSTALL.md#when-it-does-not-work), [joining](USE.md#join), [in the background](USE.md#with-the-screen-off) | [What it says](USE.md#what-it-says) |
| Know how the phone and the station prove who they are | [How a sign-in is confirmed](SIGN_IN.md) | [What comes next](SIGN_IN.md#what-comes-next) |
| Know what the station learns about you | [What leaves the phone](PRIVACY.md) | [Turn it off](USE.md#turn-it-off) |
| Carry it with you every day | [A release with your own key](INSTALL.md#for-every-day) | [Your signing key](SIGNING.md) |
| Install a new version over the old one | [One key for every update](INSTALL.md#one-key-for-every-update) | [Your signing key](SIGNING.md) |
| Know what works, and what nobody tried on a phone | [README](../README.md) | [Changelog](../CHANGELOG.md) |
| Change the app, as a person or an agent | [Rules](DEVELOP.md#rules) | [By subject](#by-subject), [Build and test](DEVELOP.md#build-and-test) |
| Publish a version, or clear old branches | [Branches and releases](RELEASES.md) | [Changelog](../CHANGELOG.md) |
| Change what the station does | [Proposed API changes](API_PROPOSALS.md) | [The station's documents](#the-stations-documents) |

## By subject

| Subject | Read | Code | Tests |
| --- | --- | --- | --- |
| Joining, one-time codes, the certificate | [Join](USE.md#join), [from a code to a login](SIGN_IN.md#from-a-code-to-a-login), [the certificate](SIGN_IN.md#the-stations-certificate), [the login](PRIVACY.md#what-stays-on-the-phone), [certificates](ANDROID.md#the-network-and-installing) | [`Join`](../core/src/main/kotlin/aetherrf/core/Join.kt), [`OneCertificate`](../core/src/main/kotlin/aetherrf/core/OneCertificate.kt), [`LoginStore`](../app/src/main/kotlin/aetherrf/app/store/LoginStore.kt), [`JoinScreens`](../app/src/main/kotlin/aetherrf/app/ui/JoinScreens.kt), [`Scanner`](../app/src/main/kotlin/aetherrf/app/ui/Scanner.kt) | [`JoinTest`](../core/src/test/kotlin/aetherrf/core/JoinTest.kt), [`DeviceCodeTest`](../core/src/test/kotlin/aetherrf/core/DeviceCodeTest.kt), [`CertificateTest`](../core/src/test/kotlin/aetherrf/core/CertificateTest.kt), [`DeviceModelTest`](../app/src/test/kotlin/aetherrf/app/DeviceModelTest.kt) |
| What the login may do | [The three choices](USE.md#join), [their scopes](SIGN_IN.md#what-the-login-may-do) | [`Rights`](../core/src/main/kotlin/aetherrf/core/Rights.kt), [`PhoneScreen`](../app/src/main/kotlin/aetherrf/app/ui/PhoneScreen.kt) | [`DeviceContract`](../core/src/test/kotlin/aetherrf/core/DeviceContract.kt), [`DeviceScreensTest`](../app/src/test/kotlin/aetherrf/app/DeviceScreensTest.kt) |
| Leaving the station, and a login that ended | [Turn it off](USE.md#turn-it-off), [when the login ends](SIGN_IN.md#when-the-login-ends), [Remove it](INSTALL.md#remove-it), [what the station keeps](PRIVACY.md#what-the-station-keeps) | [`Leaving`](../app/src/main/kotlin/aetherrf/app/Leaving.kt), [`StationClient`](../core/src/main/kotlin/aetherrf/core/StationClient.kt) | [`DeviceModelTest`](../app/src/test/kotlin/aetherrf/app/DeviceModelTest.kt) |
| Root, which the app cannot unlock yet | [A second proof](SIGN_IN.md#root-a-second-proof) |  |  |
| Cell towers | [What the counts mean](USE.md#what-the-counts-mean), [limits](ANDROID.md#what-the-phone-may-sense), [a proposal](API_PROPOSALS.md#2-one-answer-about-cell-towers-for-each-square) | [`Cells`](../core/src/main/kotlin/aetherrf/core/Cells.kt), [`PhoneSenses`](../app/src/main/kotlin/aetherrf/app/sense/PhoneSenses.kt) | [`CellsTest`](../core/src/test/kotlin/aetherrf/core/CellsTest.kt), [`PhoneSensesTest`](../app/src/test/kotlin/aetherrf/app/PhoneSensesTest.kt) |
| Wi-Fi and Bluetooth | [What the counts mean](USE.md#what-the-counts-mean), [limits](ANDROID.md#what-the-phone-may-sense) | [`Nearby`](../core/src/main/kotlin/aetherrf/core/Nearby.kt), [`WifiSense`](../app/src/main/kotlin/aetherrf/app/sense/WifiSense.kt), [`BluetoothSense`](../app/src/main/kotlin/aetherrf/app/sense/BluetoothSense.kt) | [`NearbyTest`](../core/src/test/kotlin/aetherrf/core/NearbyTest.kt), [`NearbySensesTest`](../app/src/test/kotlin/aetherrf/app/NearbySensesTest.kt) |
| Magnetic field | [What the counts mean](USE.md#what-the-counts-mean), [why it is not sent](API_PROPOSALS.md#1-a-kind-for-the-magnetic-field) | [`Sense`](../core/src/main/kotlin/aetherrf/core/Sense.kt), [`FieldSense`](../app/src/main/kotlin/aetherrf/app/sense/FieldSense.kt) | [`SwitchesTest`](../core/src/test/kotlin/aetherrf/core/SwitchesTest.kt), [`FieldSenseTest`](../app/src/test/kotlin/aetherrf/app/FieldSenseTest.kt) |
| Place, and how it is rounded | [What the phone measures](PRIVACY.md#what-the-phone-measures) | [`Place`](../core/src/main/kotlin/aetherrf/core/Place.kt), [`PlaceSense`](../app/src/main/kotlin/aetherrf/app/sense/PlaceSense.kt) | [`PlaceTest`](../core/src/test/kotlin/aetherrf/core/PlaceTest.kt) |
| Network and dead spots | [The network](ANDROID.md#the-network-and-installing), [the map](USE.md#the-screens) | [`NetworkSense`](../app/src/main/kotlin/aetherrf/app/sense/NetworkSense.kt), [`Participation`](../core/src/main/kotlin/aetherrf/core/Participation.kt) | [`ParticipationTest`](../core/src/test/kotlin/aetherrf/core/ParticipationTest.kt), [`PhoneSensesTest`](../app/src/test/kotlin/aetherrf/app/PhoneSensesTest.kt) |
| Reports: what and when | [A whole report](PRIVACY.md#a-whole-report), [how often](USE.md#with-the-screen-off) | [`Finding`](../core/src/main/kotlin/aetherrf/core/Finding.kt), [`Participation`](../core/src/main/kotlin/aetherrf/core/Participation.kt) | [`ParticipationTest`](../core/src/test/kotlin/aetherrf/core/ParticipationTest.kt), [`TooManyTest`](../core/src/test/kotlin/aetherrf/core/TooManyTest.kt) |
| Reports that wait | [What stays on the phone](PRIVACY.md#what-stays-on-the-phone) | [`Outbox`](../core/src/main/kotlin/aetherrf/core/Outbox.kt), [`ReportStore`](../app/src/main/kotlin/aetherrf/app/store/ReportStore.kt) | [`BackgroundTest`](../core/src/test/kotlin/aetherrf/core/BackgroundTest.kt), [`ReportStoreTest`](../app/src/test/kotlin/aetherrf/app/ReportStoreTest.kt) |
| An answer that is not as it should be | [What it says](USE.md#what-it-says) | [`StationClient`](../core/src/main/kotlin/aetherrf/core/StationClient.kt), [`Finding`](../core/src/main/kotlin/aetherrf/core/Finding.kt), [`Fragments`](../core/src/main/kotlin/aetherrf/core/Fragments.kt), [`PhoneEars`](../app/src/main/kotlin/aetherrf/app/play/PhoneEars.kt) | [`OddAnswersTest`](../core/src/test/kotlin/aetherrf/core/OddAnswersTest.kt), [`PicturesTest`](../app/src/test/kotlin/aetherrf/app/PicturesTest.kt) |
| Screenshots and the list of recent apps | [What stays on the phone](PRIVACY.md#what-stays-on-the-phone) | [`MainActivity`](../app/src/main/kotlin/aetherrf/app/MainActivity.kt), [`OwnPlace`](../app/src/main/kotlin/aetherrf/app/ui/OwnPlace.kt) | [`PicturesTest`](../app/src/test/kotlin/aetherrf/app/PicturesTest.kt) |
| What the station asks this phone for | [When your station asks](USE.md#when-your-station-asks), [what it learns](PRIVACY.md#what-the-phone-says-about-itself) | [`Requests`](../core/src/main/kotlin/aetherrf/core/Requests.kt), [`Answers`](../app/src/main/kotlin/aetherrf/app/Answers.kt), [`AskedCards`](../app/src/main/kotlin/aetherrf/app/ui/AskedCards.kt) | [`RequestsTest`](../core/src/test/kotlin/aetherrf/core/RequestsTest.kt), [`PhoneContract`](../core/src/test/kotlin/aetherrf/core/PhoneContract.kt), [`AsksModelTest`](../app/src/test/kotlin/aetherrf/app/AsksModelTest.kt), [`AsksScreensTest`](../app/src/test/kotlin/aetherrf/app/AsksScreensTest.kt) |
| Finding a lost phone, and its last place | [Find a lost phone](USE.md#find-a-lost-phone), [the exact place](PRIVACY.md#the-exact-place) | [`Search`](../core/src/main/kotlin/aetherrf/core/Search.kt), [`PhoneFinder`](../app/src/main/kotlin/aetherrf/app/sense/PhoneFinder.kt) | [`SearchTest`](../core/src/test/kotlin/aetherrf/core/SearchTest.kt), [`PhoneContract`](../core/src/test/kotlin/aetherrf/core/PhoneContract.kt), [`PhoneFinderTest`](../app/src/test/kotlin/aetherrf/app/PhoneFinderTest.kt), [`AsksModelTest`](../app/src/test/kotlin/aetherrf/app/AsksModelTest.kt) |
| What the phone says about itself, and doing less when asked | [When it asks for less](USE.md#when-it-asks-for-less), [what it says](PRIVACY.md#what-the-phone-says-about-itself) | [`Device`](../core/src/main/kotlin/aetherrf/core/Device.kt), [`Participation`](../core/src/main/kotlin/aetherrf/core/Participation.kt) | [`DeviceSaysTest`](../core/src/test/kotlin/aetherrf/core/DeviceSaysTest.kt), [`PhoneContract`](../core/src/test/kotlin/aetherrf/core/PhoneContract.kt) |
| Going on with the screen off | [Use](USE.md#with-the-screen-off), [limits](ANDROID.md#with-the-screen-off) | [`Keeper`](../app/src/main/kotlin/aetherrf/app/keep/Keeper.kt), [`AndroidKeeper`](../app/src/main/kotlin/aetherrf/app/keep/AndroidKeeper.kt), [`KeepService`](../app/src/main/kotlin/aetherrf/app/keep/KeepService.kt), [`Notices`](../app/src/main/kotlin/aetherrf/app/keep/Notices.kt) | [`AndroidKeeperTest`](../app/src/test/kotlin/aetherrf/app/AndroidKeeperTest.kt), [`BackgroundModelTest`](../app/src/test/kotlin/aetherrf/app/BackgroundModelTest.kt) |
| **Now** and **Signals**, and **Refresh** | [The screens](USE.md#the-screens) | [`Here`](../core/src/main/kotlin/aetherrf/core/Here.kt), [`StationReader`](../core/src/main/kotlin/aetherrf/core/StationReader.kt), [`NowScreen`](../app/src/main/kotlin/aetherrf/app/ui/NowScreen.kt), [`SignalsScreen`](../app/src/main/kotlin/aetherrf/app/ui/SignalsScreen.kt) | [`StationReaderTest`](../core/src/test/kotlin/aetherrf/core/StationReaderTest.kt), [`InterfaceScreensTest`](../app/src/test/kotlin/aetherrf/app/InterfaceScreensTest.kt) |
| The map | [The screens](USE.md#the-screens), [what is private](PRIVACY.md#what-you-use-at-the-station) | [`MapReader`](../core/src/main/kotlin/aetherrf/core/MapReader.kt), [`Mercator`](../core/src/main/kotlin/aetherrf/core/Mercator.kt), [`MapScreen`](../app/src/main/kotlin/aetherrf/app/ui/MapScreen.kt) | [`MapReaderTest`](../core/src/test/kotlin/aetherrf/core/MapReaderTest.kt) |
| Where you are on the map, and where the station is | [Where you are](USE.md#where-you-are), [what is private](PRIVACY.md#what-you-use-at-the-station) | [`Whereabouts`](../core/src/main/kotlin/aetherrf/core/Whereabouts.kt), [`PhoneWhereabouts`](../app/src/main/kotlin/aetherrf/app/sense/PhoneWhereabouts.kt), [`OwnPlace`](../app/src/main/kotlin/aetherrf/app/ui/OwnPlace.kt) | [`WhereaboutsTest`](../core/src/test/kotlin/aetherrf/core/WhereaboutsTest.kt), [`OwnPlaceTest`](../app/src/test/kotlin/aetherrf/app/OwnPlaceTest.kt) |
| Listening and television | [Listen and watch](USE.md#listen-and-watch), [limits](ANDROID.md#sound-television-and-the-microphone) | [`Tuner`](../core/src/main/kotlin/aetherrf/core/Tuner.kt), [`Live`](../core/src/main/kotlin/aetherrf/core/Live.kt), [`Fragments`](../core/src/main/kotlin/aetherrf/core/Fragments.kt), [`AndroidPlayer`](../app/src/main/kotlin/aetherrf/app/play/AndroidPlayer.kt), [`ListenScreen`](../app/src/main/kotlin/aetherrf/app/ui/ListenScreen.kt) | [`TunerTest`](../core/src/test/kotlin/aetherrf/core/TunerTest.kt), [`ListenScreensTest`](../app/src/test/kotlin/aetherrf/app/ListenScreensTest.kt), [`LiveVideoTest`](../app/src/test/kotlin/aetherrf/app/LiveVideoTest.kt) |
| Typing a frequency or channel | [Listen and watch](USE.md#listen-and-watch) | [`Dial`](../core/src/main/kotlin/aetherrf/core/Dial.kt), [`DialCards`](../app/src/main/kotlin/aetherrf/app/ui/DialCards.kt) | [`DialTest`](../core/src/test/kotlin/aetherrf/core/DialTest.kt), [`StationContract`](../core/src/test/kotlin/aetherrf/core/StationContract.kt) |
| Who found what, and other devices | [Listen and watch](USE.md#listen-and-watch), [what is private](PRIVACY.md#what-you-use-at-the-station), [a proposal](API_PROPOSALS.md#4-a-channel-says-who-found-it) | [`Found`](../core/src/main/kotlin/aetherrf/core/Found.kt), [`DialCards`](../app/src/main/kotlin/aetherrf/app/ui/DialCards.kt) | [`FoundTest`](../core/src/test/kotlin/aetherrf/core/FoundTest.kt), [`ListenScreensTest`](../app/src/test/kotlin/aetherrf/app/ListenScreensTest.kt) |
| Asking and talking | [The screens](USE.md#the-screens), [the microphone](PRIVACY.md#what-you-use-at-the-station) | [`Asker`](../core/src/main/kotlin/aetherrf/core/Asker.kt), [`PhoneEars`](../app/src/main/kotlin/aetherrf/app/play/PhoneEars.kt), [`AskScreen`](../app/src/main/kotlin/aetherrf/app/ui/AskScreen.kt) | [`AskerTest`](../core/src/test/kotlin/aetherrf/core/AskerTest.kt) |
| “Nothing” and “could not look” | [What it says](USE.md#what-it-says), [Rules](DEVELOP.md#rules) | [`Nearby`](../core/src/main/kotlin/aetherrf/core/Nearby.kt), [`InWords`](../app/src/main/kotlin/aetherrf/app/ui/InWords.kt) | [`ScreensTest`](../app/src/test/kotlin/aetherrf/app/ScreensTest.kt) |
| The simulated station | [Against the station's own program](DEVELOP.md#against-the-stations-own-program) | [`SimulatedStation`](../core/src/testFixtures/kotlin/aetherrf/core/SimulatedStation.kt), [`SimulatedPhones`](../core/src/testFixtures/kotlin/aetherrf/core/SimulatedPhones.kt), [`MeshRules`](../core/src/testFixtures/kotlin/aetherrf/core/MeshRules.kt), [`RealStation`](../core/src/testFixtures/kotlin/aetherrf/core/RealStation.kt) | [`StationContract`](../core/src/test/kotlin/aetherrf/core/StationContract.kt) |
| The look, and the README's pictures | [The pictures in the README](DEVELOP.md#the-pictures-in-the-readme) | [`Look`](../app/src/main/kotlin/aetherrf/app/ui/Look.kt), [`Parts`](../app/src/main/kotlin/aetherrf/app/ui/Parts.kt) | [`ReadmePicturesTest`](../app/src/test/kotlin/aetherrf/app/ReadmePicturesTest.kt) |
| Versions | [Versions](RELEASES.md#versions), [Publish one](RELEASES.md#publish-one) | [`app/build.gradle.kts`](../app/build.gradle.kts), [`core/build.gradle.kts`](../core/build.gradle.kts) | [`RepositoryTest`](../core/src/test/kotlin/aetherrf/core/RepositoryTest.kt) |
| The rules of this repository | [Rules](DEVELOP.md#rules), [The documents](DEVELOP.md#the-documents) |  | [`RepositoryTest`](../core/src/test/kotlin/aetherrf/core/RepositoryTest.kt), [`DocumentsTest`](../core/src/test/kotlin/aetherrf/core/DocumentsTest.kt), [`ManifestTest`](../app/src/test/kotlin/aetherrf/app/ManifestTest.kt) |

What all of it comes together in is [`AppModel`](../app/src/main/kotlin/aetherrf/app/AppModel.kt), with [`AppModelTest`](../app/src/test/kotlin/aetherrf/app/AppModelTest.kt). All requests to the station go through [`StationClient`](../core/src/main/kotlin/aetherrf/core/StationClient.kt).

## By document

### [Install](INSTALL.md)

- [Choose a way](INSTALL.md#choose-a-way)
- [What you need](INSTALL.md#what-you-need)
- [Prepare the phone](INSTALL.md#prepare-the-phone)
- [Prepare the computer](INSTALL.md#prepare-the-computer)
- [With Android Studio](INSTALL.md#with-android-studio), also [without a cable](INSTALL.md#without-a-cable)
- [Build the package, and install it with adb](INSTALL.md#build-the-package-and-install-it-with-adb)
- [For every day](INSTALL.md#for-every-day): a release with your own key, not the debug app
- [An APK that you were given](INSTALL.md#an-apk-that-you-were-given)
- [An APK without a computer](INSTALL.md#an-apk-without-a-computer)
- [Is it the right one?](INSTALL.md#is-it-the-right-one)
- [One key for every update](INSTALL.md#one-key-for-every-update)
- [Remove it](INSTALL.md#remove-it)
- [When it does not work](INSTALL.md#when-it-does-not-work)

### [Use](USE.md)

- [Join](USE.md#join), also [with a station that has no “Add a device”](USE.md#with-a-station-that-has-no-add-a-device)
- [The screens](USE.md#the-screens), also [Listen and watch](USE.md#listen-and-watch)
- [Where you are](USE.md#where-you-are), and how far the station is
- [What it says](USE.md#what-it-says), and [what the counts mean](USE.md#what-the-counts-mean)
- [When your station asks](USE.md#when-your-station-asks), also [to find a lost phone](USE.md#find-a-lost-phone), and [for less](USE.md#when-it-asks-for-less)
- [With the screen off](USE.md#with-the-screen-off)
- [Turn it off](USE.md#turn-it-off)

### [How a sign-in is confirmed](SIGN_IN.md)

- [What proves what](SIGN_IN.md#what-proves-what): the phone to the station, the station to the phone, and you to both
- [From a code to a login](SIGN_IN.md#from-a-code-to-a-login)
- [What the login may do](SIGN_IN.md#what-the-login-may-do)
- [The station's certificate](SIGN_IN.md#the-stations-certificate)
- [When the login ends](SIGN_IN.md#when-the-login-ends)
- [Root: a second proof](SIGN_IN.md#root-a-second-proof), which the app does not have yet
- [What comes next](SIGN_IN.md#what-comes-next)

### [Privacy](PRIVACY.md)

- [A whole report](PRIVACY.md#a-whole-report), word for word
- [What the phone says about itself](PRIVACY.md#what-the-phone-says-about-itself): its version, its senses and what you allow
- [When it joins](PRIVACY.md#when-it-joins): the name that you gave the phone
- [The exact place](PRIVACY.md#the-exact-place): the only two cases in which it leaves the phone
- [What the phone measures](PRIVACY.md#what-the-phone-measures), and what is left of it when it is sent
- [What stays on the phone](PRIVACY.md#what-stays-on-the-phone): the login, reports that wait, the camera
- [What you use at the station](PRIVACY.md#what-you-use-at-the-station): the radio, the agent, the microphone, the map
- [What the station keeps](PRIVACY.md#what-the-station-keeps)

### [Signing](SIGNING.md)

- [Make the key](SIGNING.md#make-the-key)
- [Build a release](SIGNING.md#build-a-release)
- [Sign an APK that you were given](SIGNING.md#sign-an-apk-that-you-were-given)
- [Let GitHub sign](SIGNING.md#let-github-sign)

### [Branches and releases](RELEASES.md)

- [Branches](RELEASES.md#branches), and how merged ones are cleared
- [Versions](RELEASES.md#versions), and what each tag promises
- [Publish one](RELEASES.md#publish-one)
- [Run a certain version](RELEASES.md#run-a-certain-version)
- [Settings, once](RELEASES.md#settings-once), on GitHub

### [Android](ANDROID.md)

- [What the phone may sense](ANDROID.md#what-the-phone-may-sense): cell towers, Wi-Fi, Bluetooth, the magnetic field
- [The network and installing](ANDROID.md#the-network-and-installing): VPN, certificates, developer registration
- [Sound, television and the microphone](ANDROID.md#sound-television-and-the-microphone)
- [With the screen off](ANDROID.md#with-the-screen-off)

### [Develop](DEVELOP.md)

- [The folders](DEVELOP.md#the-folders)
- [Build and test](DEVELOP.md#build-and-test)
- [The pictures in the README](DEVELOP.md#the-pictures-in-the-readme)
- [Against the station's own program](DEVELOP.md#against-the-stations-own-program)
- [The documents](DEVELOP.md#the-documents)
- [Rules](DEVELOP.md#rules)

### [Proposed API changes](API_PROPOSALS.md)

- [1. A kind for the magnetic field](API_PROPOSALS.md#1-a-kind-for-the-magnetic-field)
- [2. One answer about cell towers for each square](API_PROPOSALS.md#2-one-answer-about-cell-towers-for-each-square)
- [3. A connection says when a new certificate is coming](API_PROPOSALS.md#3-a-connection-says-when-a-new-certificate-is-coming)
- [4. A channel says who found it](API_PROPOSALS.md#4-a-channel-says-who-found-it)
- [5. The newest counts of a source, without places](API_PROPOSALS.md#5-the-newest-counts-of-a-source-without-places)
- [Done since](API_PROPOSALS.md#done-since)

### Beside these

- [README](../README.md): what the app does, what is built and what was not tried
- [Changelog](../CHANGELOG.md): what changed in each version
- [CLAUDE.md](../CLAUDE.md): where an agent begins

## The station's documents

The station is another repository. These are the ones that the app depends on, on its `main`.

| Subject | Read there |
| --- | --- |
| Phones and others as sources, and what is done with their data | [MESH.md](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md) |
| Reaching it with Tailscale or at home | [PHONE.md](https://github.com/lithix-src/aethrf/blob/main/docs/PHONE.md) |
| Logins, and codes that work once | [CLIENTS.md](https://github.com/lithix-src/aethrf/blob/main/docs/CLIENTS.md), [the authority matrix](https://github.com/lithix-src/aethrf/blob/main/docs/specs/AUTH_MATRIX.md) |
| Root: the fingerprint before what only an owner may do | [ROOT.md](https://github.com/lithix-src/aethrf/blob/main/docs/ROOT.md) |
| What each answer means | [CONTRACT.md](https://github.com/lithix-src/aethrf/blob/main/docs/specs/CONTRACT.md), [openapi.yaml](https://github.com/lithix-src/aethrf/blob/main/api/openapi.yaml) |
| Refreshing, channels and television | [REFRESH.md](https://github.com/lithix-src/aethrf/blob/main/docs/REFRESH.md), [CHANNELS.md](https://github.com/lithix-src/aethrf/blob/main/docs/CHANNELS.md), [TELEVISION.md](https://github.com/lithix-src/aethrf/blob/main/docs/TELEVISION.md) |
| Its agent, its model and its voice | [DISCUSS.md](https://github.com/lithix-src/aethrf/blob/main/docs/DISCUSS.md), [MODELS.md](https://github.com/lithix-src/aethrf/blob/main/docs/MODELS.md), [VOICE.md](https://github.com/lithix-src/aethrf/blob/main/docs/VOICE.md) |
| Its map | [MAP.md](https://github.com/lithix-src/aethrf/blob/main/docs/MAP.md) |
