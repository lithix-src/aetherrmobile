# Develop

Back to the [README](../README.md) and the [index](INDEX.md).

## Contents

- [The folders](#the-folders)
- [Build and test](#build-and-test)
- [The pictures in the README](#the-pictures-in-the-readme)
- [Against the station's own program](#against-the-stations-own-program)
- [The documents](#the-documents)
- [Rules](#rules)
- [See also](#see-also)

## The folders

| Folder | Has | Needs |
| --- | --- | --- |
| [`core`](../core) | The station's API, joining, what is reported and when. No Android | Java 17 or newer |
| [`core/src/testFixtures`](../core/src/testFixtures/kotlin/aetherrf/core) | The simulated station and the made-up senses | |
| [`app`](../app) | What asks Android, the encrypted login, and the screens | The Android SDK |

Which file does what, with its tests, is in the [index by subject](INDEX.md#by-subject).

## Build and test

Gradle checks its own download against the SHA-256 in `gradle/wrapper/gradle-wrapper.properties`. For a newer Gradle run `./gradlew wrapper` with `--gradle-version` and `--gradle-distribution-sha256-sum`, twice, so that the wrapper itself is renewed too. The workflow names each action by its commit, with the version behind it.

What has to be installed: [prepare the computer](INSTALL.md#prepare-the-computer).

```sh
cd core && ../gradlew test                    # the core, on any computer
./gradlew :app:testDebugUnitTest              # the app and its screens. Pictures go to build/shots
./gradlew :app:lintDebug :app:assembleDebug   # the APK, in app/build/outputs/apk/debug
```

GitHub does not check pull requests. So run all three before you open one, and say in it what passed. GitHub runs them only on
`main`, or when someone starts [**check**](../.github/workflows/check.yml) by hand under **Actions**.

Start each change on a new branch from the newest `main`, and delete it once it is merged. [Branches and releases](RELEASES.md#branches) has that, and [how a version is tagged](RELEASES.md#publish-one).

## The pictures in the README

They are all as one phone shows them, 780 x 1688 pixels. `ReadmePicturesTest` makes them, and `RepositoryTest` checks
that each has this size and is in the README. After a change of a screen, make them again. The map in them comes from a clone of the station:

```sh
AETHERRF_MAP=/path/to/aethrf/internal/ui/static/map ./gradlew :app:testDebugUnitTest --tests '*ReadmePicturesTest'
cp build/shots/readme/*.png docs/screens/
```

## Against the station's own program

The simulated station answers as the contract says. So that the two cannot drift apart, `StationContract` runs against both. Build the station's
test program from the commit that `.github/workflows/check.yml` names, and tell the tests where it is. Without it they are skipped, and say so. `DeviceContract` does the same for one-time codes, over the encrypted port with the station's own certificate.

`PhoneContract` tries what a station [asks a phone for](USE.md#when-your-station-asks). It says that it was skipped if the station cannot do that yet, which held for its `main` on 2026-12-31.

The commit is the one that brought one-time codes. A station from before it (`483a3e4`) is still supported, and `--tests '*RealStationContract'` passes against it.

```sh
git clone https://github.com/lithix-src/aethrf station && cd station && git checkout d701e45
go build -o /tmp/station ./tests/ui/station
cd ../aetherrmobile/core && AETHERRF_TEST_STATION=/tmp/station ../gradlew test
```

## The documents

`DocumentsTest` fails if a link leads nowhere, a section is missing from the [index](INDEX.md) or from the contents of its document, or a document does not lead on. So:

- **A new document** begins with the way back to the README and the index and with its **Contents**, and ends with **See also**: two related documents or more, each with why. It goes into the contents of the README and into the index.
- **A new or renamed section** goes into the contents of its document, in the same order, and into the [index](INDEX.md#by-document).
- **A new subject** gets a row in [By subject](INDEX.md#by-subject), with its code and tests. No test notices if that is missing.
- Say a thing in one place, and link to that section from the others. The links to the station go to its `main`, and no test looks at them.

## Rules

- Tests before code. Never weaken one to make code pass.
- Receive only. Counts and levels, never a name or an address: [what leaves the phone](PRIVACY.md). A place is rounded to about 1 km, and [finding a lost phone](PRIVACY.md#the-exact-place) is the only exception. “Nothing” and “could not look” stay apart.
- No location, station address, login or key in the repository, logs, tests or pictures. Tests use the observatory of Greenwich and `station.example.ts.net`.
- No file over 400 lines. Every document is linked from the README. `RepositoryTest` and `DocumentsTest` check all of this.
- The station is another repository. What it would need goes into [Proposed API changes](API_PROPOSALS.md).
- Say what was not tried on a real phone.

## See also

- [What Android allows](ANDROID.md): read it before you change a sense or what happens out of sight.
- [What leaves the phone](PRIVACY.md): its two reports are samples that a test sends.
- [Branches and releases](RELEASES.md): from a merged change to a version.
- [Signing](SIGNING.md): a release with the owner's key.
- [Changelog](../CHANGELOG.md): a change that someone can notice is told there.
