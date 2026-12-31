# Your own server

Settings → Your own server: an address and an optional key. After each night, and again whenever you change its marks or note, Hark sends

```
POST <address>
Authorization: Bearer <key>
Content-Type: application/json
```

Any 2xx answer counts as received. Otherwise it tries again later, also after a reboot. `id` stays the same when a night is sent again: replace the old one. Connecting a server sends all nights there are. Plain `http` is allowed only to private, Tailscale and `.local`/`.lan` addresses. Redirects are not followed.

A page can offer a connect button: `hark://connect?url=<address>&token=<key>` (both URL-encoded). Hark asks before it accepts.

```json
{
  "schema": 1, "app": "hark/1.1.0", "id": "c60f7824-…",
  "day": "2026-12-31",
  "start": "2026-12-30T23:22:48+02:00", "end": "2026-12-31T07:02:10+02:00", "timezone": "Europe/Sofia",
  "recorded_s": 27562, "lost_s": 0, "cut_off": false,
  "snore_s": 4916, "light_s": 1067, "loud_s": 2562, "very_loud_s": 1287, "snore_pct": 17.8, "score": 18,
  "peak_db": 65.3, "avg_snore_db": 54.3, "noise_db": 34.4,
  "pauses": 3, "longest_pause_s": 21.5, "coughs": 2, "talks": 1, "talk_s": 3.4,
  "factors": ["alcohol"], "feeling": 3, "note": "", "battery_used_pct": 4,
  "moments": [{"kind": "pause", "at": "2026-12-31T02:30:18+02:00", "duration_s": 13.2, "db": 47.9}],
  "minutes": {"snore_s": [0, 58], "peak_db": [35, 53], "noise_db": [33, 35]}
}
```

- `day` is the morning. `minutes` has one value per minute from `start`.
- `lost_s`: time the microphone was taken by something else. `cut_off`: the recording ended by itself.
- `moments`: the kept clips, `snore`, `pause` or `talk`; `db` is the loudest level (for a pause, of the snore that ended it).
- `talks`, `talk_s`: speech in the night, how many times and for how long (since 1.1.0). It may be somebody else's.
- `feeling` 1-5 or null. `battery_used_pct` null when on the charger.
- `factors`: `alcohol late_meal blocked_nose on_back exhausted sedative smoking`, and against snoring `on_side nasal_strip nasal_spray mouth_tape mouthpiece high_pillow cpap`.
- `pauses` are silences, not measured breathing: see [HOW-IT-WORKS.md](HOW-IT-WORKS.md).

Sound is never sent.
