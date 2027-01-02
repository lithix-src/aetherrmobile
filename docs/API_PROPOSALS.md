# Proposed changes to the station's API

Back to the [README](../README.md) and the [index](INDEX.md). For whoever builds the station. Read at commit `d701e45`. Nothing there was changed, and the app works without all of them. What the station's project agreed to on 2026-12-31 says so, and none of it was on its `main` on 2027-01-02.

## Contents

- [1. A kind for the magnetic field](#1-a-kind-for-the-magnetic-field)
- [2. One answer about cell towers for each square](#2-one-answer-about-cell-towers-for-each-square)
- [3. A connection says when a new certificate is coming](#3-a-connection-says-when-a-new-certificate-is-coming)
- [4. A channel says who found it](#4-a-channel-says-who-found-it)
- [5. The newest counts of a source, without places](#5-the-newest-counts-of-a-source-without-places)
- [Done since](#done-since)
- [See also](#see-also)

## 1. A kind for the magnetic field

Agreed, and not built yet. Today the station answers `400` to it. The app [shows the value](USE.md#what-the-counts-mean) only on the phone until this exists.

```json
{"kind": "magnetic", "state": "found", "basis": "measured", "field_ut": 48.2}
```

- `field_ut` is the total strength in microtesla, a number from 0 to 10000, only with `found`.
- `nothing` makes no sense, because the Earth always has a field. The station should refuse it, and take `found` and `not_looked`.
- Steel, cars and speakers change the value, so it should never raise an alarm.

## 2. One answer about cell towers for each square

Agreed, and not built yet. The station keeps the newest finding for each technology in a square. A `cellular` finding without a technology, `nothing` or `not_looked`, therefore
stays beside a newer one that found 4G there. A newer finding of a kind could remove older ones of the same source, kind and square that have no technology.
The app says `nothing` for each technology that it saw before and that is gone.

## 3. A connection says when a new certificate is coming

Agreed in another form, and not built yet: the code will also name the [key](SIGN_IN.md#what-comes-next) of the certificate, which stays the same. The station makes a new certificate of its own when its addresses change, and before the old one ends. A phone that joined with the old fingerprint then
trusts nothing at that address, which is right, and has to [join again](USE.md#join). While the old one is still valid, the station could tell a login the fingerprint of the next one.

The station's draft of 2027-01-02 has `key` beside `cert`: the SHA-256 of the public key in its usual form (SubjectPublicKeyInfo, DER), as 64 lowercase hexadecimal digits. It fits Android. The app needs these three things written down:

- `key` is only for the station's own port, and never for an address with a usual certificate such as Tailscale's.
- A phone that joined before can take the key from the certificate that it trusts already. So it does not have to join again.
- Another key at the address does not mean that the login ended. The app then sends nothing, and tries again later.

## 4. A channel says who found it

Built on a branch of the station as `detected_by`, for the last 7 days, and the app reads it where it is there. Otherwise `GET /v1/channels` has only what the station's own radios found. The app reads `signals` of `GET /v1/mesh` beside it, and [puts the two together](USE.md#listen-and-watch) by itself. The station could do that for every client:

```json
{"frequency_hz": 101100000, "title": "101.1 MHz", "state": "not_found", "found_by": [
  {"source_id": "tablet", "name": "Tablet", "state": "found", "basis": "person", "found_at": "2026-12-31T12:00:00Z"}]}
```

- `state` of a source is `found`, `nothing` or `not_looked`, as in the mesh. The station's own radios can stand there too, with `receiver_id`.
- A channel that only a source found is in the list, with a `state` of its own. The name `not_found` is only an example.
- Counts of cell towers, Wi-Fi and Bluetooth are no channels, and stay in the mesh.

## 5. The newest counts of a source, without places

What a source counted is only in `places` of `GET /v1/mesh`. So a login without `locate` cannot see how many networks another device found, although a count says nothing about a place. Each entry of `sources` could have
the newest finding of each kind.

## Done since

The station's one-time codes brought what stood here before: a code only for a device, logins without a recipe, and a login that ends itself.

## See also

- [How a sign-in is confirmed](SIGN_IN.md): what the app and the station do today.
- [A whole report](PRIVACY.md#a-whole-report): what the app sends today.
- [Against the station's own program](DEVELOP.md#against-the-stations-own-program): how to try a changed station with the app.
- At the station: [reports from a program](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md#from-a-program) and its [contract](https://github.com/lithix-src/aethrf/blob/main/docs/specs/CONTRACT.md).
