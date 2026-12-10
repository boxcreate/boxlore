# `/v2/home/section` fixtures

Copies of the server's own answers to `GET /v2/home/section`, built from synthetic shows (invented
titles, no listener data), not recorded. The server's tests write them; copy the same files into
both app fixture folders (`core/catalog` and `feature/home`) whenever they change, so a change on
either side shows in the other's tests:

| File | What it is |
|---|---|
| `default_morning.json`, `default_afternoon.json`, `default_evening.json`, `default_late_night.json` | One `ok` answer per default section: its header mark, three rows and one reserve row of eight shows each |
| `campaign_example.json` | A campaign answer: a still header icon with an outline, a compact list and three episode rails, the outline sent once |
| `app-contract.json` | What the server may send: every title key (`stringKeys`; the app's string tables must resolve all of them), the outlines it ships by ID (`outlines`), and the icon, mark and layout names |
