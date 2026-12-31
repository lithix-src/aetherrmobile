# Proposed changes to the station's API

Back to the [README](../README.md) and the [index](INDEX.md). For whoever builds the station. Read at commit `d701e45`. Nothing there was changed, and the app works without all of them.

## Contents

- [1. A kind for the magnetic field](#1-a-kind-for-the-magnetic-field)
- [2. One answer about cell towers for each square](#2-one-answer-about-cell-towers-for-each-square)
- [3. A connection says when a new certificate is coming](#3-a-connection-says-when-a-new-certificate-is-coming)
- [Done since](#done-since)
- [See also](#see-also)

## 1. A kind for the magnetic field

Today the station answers `400` to it. The app [shows the value](USE.md#what-the-counts-mean) only on the phone until this exists.

```json
{"kind": "magnetic", "state": "found", "basis": "measured", "field_ut": 48.2}
```

- `field_ut` is the total strength in microtesla, a number from 0 to 10000, only with `found`.
- `nothing` makes no sense, because the Earth always has a field. The station should refuse it, and take `found` and `not_looked`.
- Steel, cars and speakers change the value, so it should never raise an alarm.

## 2. One answer about cell towers for each square

The station keeps the newest finding for each technology in a square. A `cellular` finding without a technology, `nothing` or `not_looked`, therefore
stays beside a newer one that found 4G there. A newer finding of a kind could remove older ones of the same source, kind and square that have no technology.
The app says `nothing` for each technology that it saw before and that is gone.

## 3. A connection says when a new certificate is coming

The station makes a new certificate of its own when its addresses change, and before the old one ends. A phone that joined with the old fingerprint then
trusts nothing at that address, which is right, and has to [join again](USE.md#join). While the old one is still valid, the station could tell a login the fingerprint of the next one.

## Done since

The station's one-time codes brought what stood here before: a code only for a device, logins without a recipe, and a login that ends itself.

## See also

- [A whole report](PRIVACY.md#a-whole-report): what the app sends today.
- [Against the station's own program](DEVELOP.md#against-the-stations-own-program): how to try a changed station with the app.
- At the station: [reports from a program](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md#from-a-program) and its [contract](https://github.com/lithix-src/aethrf/blob/main/docs/specs/CONTRACT.md).
