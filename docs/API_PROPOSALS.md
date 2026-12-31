# Proposed changes to the station's API

Back to the [README](../README.md). For whoever builds the station. Read at commit `c171b4f`. Nothing there was changed, and the app works without all of them.

## 1. A kind for the magnetic field

Today the station answers `400` to it. A later version of the app will show the value only on the phone until this exists.

```json
{"kind": "magnetic", "state": "found", "basis": "measured", "field_ut": 48.2}
```

- `field_ut` is the total strength in microtesla, a number from 0 to 10000, only with `found`.
- `nothing` makes no sense, because the Earth always has a field. The station should refuse it, and take `found` and `not_looked`.
- Steel, cars and speakers change the value, so it should never raise an alarm.

## 2. A code only for the app

A command such as `task phone:app` would print a code with `observe`, `locate` and `report`, and no owner's login. The app takes such a code already.

## 3. Logins without a recipe

`POST /v1/admin/clients` refuses a login without `profiles`, although these three scopes never use one. The app names one of the station's recipes, and cannot start it.

## 4. A login that ends itself

A phone cannot end its own login, so after **Disconnect** the owner has to. `POST /v1/me/revoke` for any login would do it.

## 5. One answer about cell towers for each square

The station keeps the newest finding for each technology in a square. A `cellular` finding without a technology, `nothing` or `not_looked`, therefore
stays beside a newer one that found 4G there. A newer finding of a kind could remove older ones of the same source, kind and square that have no technology.
The app says `nothing` for each technology that it saw before and that is gone.
