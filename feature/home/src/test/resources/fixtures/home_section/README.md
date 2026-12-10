# `/v2/home/section` fixtures

Synthetic answers written from the route's contract (invented shows, no listener data), not
recorded. They mirror the server's default schedule and its shared lists, so a change on either
side updates both in the same pair of changes:

| File | What it is |
|---|---|
| `default_morning.json`, `default_afternoon.json`, `default_evening.json`, `default_late_night.json` | One `ok` answer per default section: header, three rows and one reserve row of four shows each |
| `home_app_string_keys.json` | Every title key the default schedule sends; the app's string tables must resolve all of them |
| `home_outlines.json` | The outlines the server ships, by ID (none yet) |
