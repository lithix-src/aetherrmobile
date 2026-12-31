# Develop

Back to the [README](../README.md).

| Folder | Has | Needs |
| --- | --- | --- |
| `core` | The station's API, joining, what is reported and when. No Android | Java 17 or newer |
| `core/src/testFixtures` | The simulated station and the made-up senses | |
| `app` | What asks Android, the encrypted login, and the screens | The Android SDK |

```sh
cd core && ../gradlew test                    # the core, on any computer
./gradlew :app:testDebugUnitTest              # the app and its screens. Pictures go to build/shots
./gradlew :app:lintDebug :app:assembleDebug   # the APK, in app/build/outputs/apk/debug
```

The pictures in the README are all as one phone shows them, 780 x 1688 pixels. `ReadmePicturesTest` makes them, and `RepositoryTest` checks
that each has this size and is in the README. After a change of a screen, make them again. The map in them comes from a clone of the station:

```sh
AETHERRF_MAP=/path/to/aethrf/internal/ui/static/map ./gradlew :app:testDebugUnitTest --tests '*ReadmePicturesTest'
cp build/shots/readme/*.png docs/screens/
```

GitHub does not check pull requests. So run all of the above before you open one, and say in it what passed. GitHub runs them only on
`main`, or when someone starts **check** by hand under **Actions**.

Start each change on a new branch from the newest `main`, and delete it once it is merged. [Branches and releases](RELEASES.md) has that, and how a version is tagged.

## Against the station's own program

The simulated station answers as the contract says. So that the two cannot drift apart, `StationContract` runs against both. Build the station's
test program from the commit that `.github/workflows/check.yml` names, and tell the tests where it is. Without it they are skipped, and say so. `DeviceContract` does the same for one-time codes, over the encrypted port with the station's own certificate.

The commit is the one that brought one-time codes. A station from before it (`483a3e4`) is still supported, and `--tests '*RealStationContract'` passes against it.

```sh
git clone https://github.com/lithix-src/aethrf station && cd station && git checkout d701e45
go build -o /tmp/station ./tests/ui/station
cd ../aetherrmobile/core && AETHERRF_TEST_STATION=/tmp/station ../gradlew test
```

## Rules

- Tests before code. Never weaken one to make code pass.
- Receive only. Counts and levels, never a name or an address. “Nothing” and “could not look” stay apart.
- No location, station address, login or key in the repository, logs, tests or pictures. Tests use the observatory of Greenwich and `station.example.ts.net`.
- No file over 400 lines. Every document is linked from the README. `RepositoryTest` checks all of this.
- The station is another repository. What it would need goes into [Proposed API changes](API_PROPOSALS.md).
- Say what was not tried on a real phone.
