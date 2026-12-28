# Scenic routes

`scenic.json` is the list of ready-made routes in RoutMeShort. The app ships with a copy and checks this file on GitHub about once a week.

To change a route:
1. Edit `scenic.json` here on GitHub and save (commit) it.
2. Raise `"version"` by one, or phones won't take the new file.
3. The "Check scenic routes" action checks the file. If it fails, the message says what to fix.

Each stop: `name`, `lat`, `lng`, `visit` (minutes), and optionally `night` (you can sleep there), `pass` (drive through), `wine` (a wine farm), `note`, `note_af`.

To add a route you planned in the app: open the route, choose **Export as scenic route** in the menu, and paste the text into the `routes` list. Fill in `about`, `season` and the Afrikaans fields.
