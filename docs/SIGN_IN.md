# How a sign-in is confirmed

Back to the [README](../README.md) and the [index](INDEX.md).

What proves to the station that this is your phone, what proves to the phone that this is your station, and what is planned. For owners, and for whoever changes either side.
The station decides all of it. Compared with its `main` at commit `207771d` on 2027-01-02. What to press is in [Join](USE.md#join).

## Contents

- [What proves what](#what-proves-what)
- [From a code to a login](#from-a-code-to-a-login)
- [What the login may do](#what-the-login-may-do)
- [The station's certificate](#the-stations-certificate)
- [When the login ends](#when-the-login-ends)
- [Root: a second proof](#root-a-second-proof)
- [What comes next](#what-comes-next)
- [See also](#see-also)

## What proves what

| To prove | It takes | In the app |
| --- | --- | --- |
| This phone may join | A code that an owner made. It works once, for 15 minutes | **Built** |
| This is the phone that joined | A secret that the phone made itself. The station knows only its SHA-256 | **Built** |
| This is your station | Its certificate: a usual one with Tailscale, and on the station's own port exactly the one in the code | **Built** |
| You are at the phone, before anything that only an owner may do | [Root](#root-a-second-proof): your fingerprint or screen lock | **Not built.** The station has its side |

Being in the same network, or in the same Tailscale, proves nothing. The station asks for a login on every network port.

## From a code to a login

The code of **Add a device** is a link such as `https://station.example.ts.net/#device=rfc_once_…`. For the station's own port it also has `&cert=…`.

1. The app reads the address, the code and `cert`. It takes only `https`, and refuses a link whose `cert` it cannot read.
2. It makes a secret of 160 random bits, and keeps it encrypted before the first try.
3. It sends the SHA-256 of that secret to `POST /v1/me/secret`, with the code as the bearer credential.
4. After `200` it looks at [what the login may do](#what-the-login-may-do). Then it forgets the code, and from then on the secret is the login.

| Answer | It means | What the app does |
| --- | --- | --- |
| None | Nobody knows whether it arrived | Keeps the secret, and sends the same again when you press **Join** |
| `410 code_used` | Somebody else used the code | Tells you to revoke that login at once |
| `410 code_expired` | It is older than 15 minutes, or an owner cancelled it | Asks for a new code |
| `401` | The station does not know the code | Asks for a new code |
| `200`, with a login of an owner or a broker, or with `manage`, `audit` or `override_rf_params` | The code was made for something else | Ends that login, keeps nothing, and asks for a code of **Add a device** |

Two commands at the station print other codes:

| Command | Its code is | In the app |
| --- | --- | --- |
| `task phone:link` | A one-time code that signs a **browser** in as the owner | Refused. Use **Add a device** |
| `task phone:app` | The login itself, for reporting and viewing, over Tailscale only. It is no one-time code, so clear the window afterwards | Taken |

A station from before one-time codes is [joined as before](USE.md#with-a-station-that-has-no-add-a-device). If the app cannot end the owner's login of such a code, it keeps the name of that login, never its secret, and says **Still valid** until you ended it.

## What the login may do

Whoever makes the code chooses, and the station checks it with every request. None of the three is an owner's login.

| Choice | Scopes |
| --- | --- |
| **Report only** | `report` |
| **Report and view** | `report`, `observe`, `locate` |
| **Report, view and control** | Those, and `submit`, `cancel`, `live`, `discuss` |

What the app shows for each is in [Join](USE.md#join). More than that needs a new code, and never comes by itself. A scope that the app does not know is taken, and nothing is done with it.

## The station's certificate

| The way | How the phone checks it |
| --- | --- |
| An address with a usual certificate, such as Tailscale's | As Android does everywhere. The code has no `cert` |
| The station's own port | `cert` is the SHA-256 of the certificate that the station made itself. The app takes that one for this station, and no other. Its name and dates do not matter |

If something else answers, the app says **Not your station** and sends it nothing. That does not mean that the login ended: another network can have a device at the same address.

The station makes a new certificate if it gets other addresses, if it lost its data, or when the old one is over, after 5 years. Until [the key is in the code](#what-comes-next), the phone then has to join again.

## When the login ends

| The station answers | It means | What the app does |
| --- | --- | --- |
| `401` | The login was ended | Stops, deletes the reports that wait, and asks you to join again |
| `403` to a report | The login may not do this | Stops in the same way |
| `404` to a report | An owner removed this phone from the sources | Stops in the same way |
| `429` | Too many reports | Waits as long as `Retry-After` says, and keeps them |

- **From the phone:** [**Disconnect**](USE.md#turn-it-off) sends `POST /v1/me/revoke`. The station ends the login and deletes what this phone reported.
- **From the station:** an owner revokes the login under Settings, Access & agents. That does the same at once, and also ends root and the key for it.

## Root: a second proof

With [root](https://github.com/lithix-src/aethrf/blob/main/docs/ROOT.md) turned on at the station, a copied login of an owner is not enough: logins, limits, root itself and deleting recordings need a second proof.
It is off until an owner turns it on. Agents and brokers never have it. Root does not change joining, reporting, viewing or listening.

**The app cannot unlock root yet.** Today that works on the station's page, with a fingerprint, the screen lock or a code. The station is ready for an app, and this is what the app will do:

1. **Once:** make a P-256 key in the Android Keystore that asks for the fingerprint or screen lock before each signature. Get a question with `POST /v1/root/challenge` and `{"purpose": "enroll"}`, sign it, and send the public half to `POST /v1/admin/root/keys`. That takes root, for example from the code that `task root:phone` shows.
2. **Each time:** ask with `{"purpose": "unlock"}`, sign the text in `sign` exactly as it came, with ECDSA and SHA-256, and send it to `POST /v1/root/unlock` with `"way": "device_key"`.
3. Send the token from the answer as `AetherRF-Root` beside the login. It is good for 15 minutes, for this login only, and stays in memory.

| Answer | It means |
| --- | --- |
| `403 root_needed` | This login may do it once it is unlocked. `403 forbidden` means never |
| `403 forbidden` to unlocking | The signature or the code is wrong, or the code was used or is over |
| `409 invalid_state` | The question was used, or is older than a minute. Ask for a new one. The station's document on `main` still says `403` here, and its program answers `409` |
| `429 too_many_attempts` | Too many wrong codes. Signatures never wait |

The screen lock opens root too. So whoever has the phone and its PIN can have root, until the login is ended.

## What comes next

| What | At the station | In the app |
| --- | --- | --- |
| The code also names the **key** of the station's certificate, as `key` beside `cert`. A new certificate with the same key then needs no new code | A draft, and nothing is built | [Agreed](API_PROPOSALS.md#3-a-connection-says-when-a-new-certificate-is-coming). Waits until the name and form are settled |
| A key for root in the app | On `main` | Planned, with the first screen that needs root |
| **Connect a phone** in the menu, and a list of devices where an owner ends the access of one | Built on a branch, not on `main` | The code is the same one |
| [What the station asks this phone for](USE.md#when-your-station-asks). Only an owner may ask, or a login that unlocked root just then. Trusting the phone and [finding it](USE.md#find-a-lost-phone) take root | Built on a branch, not on `main` | Built |

Not tried: whether a real phone's Keystore and the station agree about root. Joining worked once on a phone with Android 17.

## See also

- [Join](USE.md#join): what to press, and [Turn it off](USE.md#turn-it-off) for the way out.
- [What stays on the phone](PRIVACY.md#what-stays-on-the-phone): where the login is kept.
- [Certificates and VPN](ANDROID.md#the-network-and-installing): what Android allows.
- [Proposed API changes](API_PROPOSALS.md): what the station would need.
- At the station: [Add a device](https://github.com/lithix-src/aethrf/blob/main/docs/MESH.md#add-a-device), [codes that work once](https://github.com/lithix-src/aethrf/blob/main/docs/CLIENTS.md#a-code-that-works-once), [root](https://github.com/lithix-src/aethrf/blob/main/docs/ROOT.md) and [who may do what](https://github.com/lithix-src/aethrf/blob/main/docs/specs/AUTH_MATRIX.md).
