# Route Me Short

Android app that finds the best order to visit any number of addresses, shows the arrival time at every stop, and guides you there with a minimalist arrow.

Developed by **Houtenhuiz Development Studio**, Bloemfontein, South Africa.
info@houtenhuiz.co.za, +27 72 872 8080

## What it does
- **Plan**: name a route, add stops by typing, voice, pasted list, Excel or CSV file, Google Maps link, contacts or a pin on the map. No limit on stops. Routes can repeat daily, weekly or monthly.
- **Nearby**: fuel, food, shops, places to sleep, cash and help around you or around a stop, one tap to add.
- **Per stop**: visit time (moves every later arrival), arrival window, contact, phone, email, note, tick list, parcels with barcode scanning, photos, signature and your own fields. Earlier visits suggest the visit time.
- **Navigation**: one arrow, one distance, street names and the arrival time, for driving and walking. Sounds, voice, both or silent. Continues after a closed app. An Android Auto screen is included, but real cars only show it when the app is installed through Google Play (an internal test track is enough).
- **Weather**: forecast at the time you reach each stop, with warnings for storms, heavy rain, strong wind, fog, heat and frost. These are worked out from the forecast and are not official warnings.
- **Records**: proof of visit as PDF, and a travel logbook by South African tax year as Excel or PDF, with business and private trips, reasons, odometer readings and fuel cost.
- **Vehicles and drivers**: any number, each route with its own. Every vehicle has its own logbook with the details SARS asks for, and an estimate from the SARS cost table (2027 tax year; add the new table to `CostScale` each March).
- **Travel report**: planned against actual times and distance, average and top speed, time standing still, on-time arrivals, fuel, driver and vehicle, as PDF or Excel. Navigation includes the drive back to the end point.
- **Slips**: photograph a fuel or repair slip and the app reads the amount, litres and date on the phone itself. Measures the real fuel use, fills the cost columns of the logbook and estimates a claim from actual costs (wear and tear uses the R800 000 limit of the 2026 tax guides; check it each year in `Costs`).
- **Summaries and invoices**: kilometres, hours, costs and on-time visits per vehicle and driver each month; invoices with or without 15% VAT from the kilometres and time of a visit.
- **Care**: reminders for licence discs, services, tyres and driver's licences, and a vehicle check with photos and a signature.
- **Load and splitting**: weight and parcel limits per vehicle; one list of stops divided over up to six vehicles.
- **On the road**: speed limits where OpenStreetMap has them, and a ready-made message to the next client, always sent by hand.
- **Forgotten drives** (off by default): records a drive when navigation wasn't started. Needs location "all the time", so a Play Store release needs Google's approval for that permission.
- **Copy a route** and choose which stops to take along.
- **Safety**: daily backup to a folder of your choice, including photos. Offline map download. Home screen widget. English and Afrikaans.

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
| `sys` | Daily backup, widget, offline maps, Android Auto |
| `nav` | Navigation session, background service, sounds and voice |
| `ui` | Screens (Jetpack Compose) |

`build.yml` tests and releases the app on every push to `main`. `uitest.yml` (run by hand or on a push to `uitest`) drives a whole leg on an emulator and stores screenshots on the `screens` branch.

## Services
Map data © OpenStreetMap contributors (ODbL). Map tiles by OpenFreeMap, search by Photon (komoot), routing by FOSSGIS (OSRM) and optionally openrouteservice by HeiGIT, weather by Open-Meteo (free for non-commercial use only), nearby places by Photon and Overpass, speed limits by the public Valhalla server of FOSSGIS. These are free, shared services with fair-use limits: check their terms, and move to paid or own servers, before a public release.
