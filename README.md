# Route Me Short

Android app that finds the best order to visit any number of addresses, shows the arrival time at every stop, and guides you there with a minimalist arrow.

Developed by **Houtenhuiz Development Studio**, Bloemfontein, South Africa.
info@houtenhuiz.co.za, +27 72 872 8080

## What it does
- Add stops by typing, voice, pasted list, Google Maps link or coordinates, contacts or a pin on the map. There is no limit on stops.
- Set a visit time per stop. Changing it moves every later arrival time.
- Optional per stop: arrival window, date, must visit or optional, fixed place in the route, contact, phone, note, photo and your own fields.
- Driving and walking navigation: one arrow, one distance, the arrival time, chimes, optional voice (English or Afrikaans), automatic new route after a wrong turn.
- WhatsApp arrival message, PDF trip sheet, km log with CSV export, saved places, backup and restore.

## Install
Download the newest APK from [Releases](../../releases) and open it on the phone.

## Signing
Add these repository secrets so every build is signed with the same studio key and installs over the previous one:
`HOUTENHUIZ_KEYSTORE_BASE64` and `HOUTENHUIZ_STORE_PASSWORD` (key alias `houtenhuiz`).
Without them, each build gets a one-off key and the old version must be uninstalled first.

## Code
| Folder | Contents |
|---|---|
| `core` | Optimiser, timeline, navigation engine, address parser. No Android code, fully unit tested. |
| `data` | Storage, address search and routing services |
| `nav` | Navigation session, background service, sounds and voice |
| `ui` | Screens (Jetpack Compose) |

`build.yml` tests and releases the app on every push to `main`. `uitest.yml` (run by hand) drives a whole leg on an emulator and stores screenshots on the `screens` branch.

## Services
Map data © OpenStreetMap contributors (ODbL). Map tiles by OpenFreeMap, search by Photon (komoot), routing by FOSSGIS (OSRM) and optionally openrouteservice by HeiGIT. These are free, shared services with fair-use limits: check their terms, and move to paid or own servers, before a public release.
