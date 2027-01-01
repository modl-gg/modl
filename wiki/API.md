# API

There is no separate public API. Scripts and bots use the plugin's Minecraft API with an API key. Read [Stability](#stability) first.

| Prefix | Auth | Body | For |
|---|---|---|---|
| `/v1/minecraft/**` | `X-API-Key` | JSON | Scripts (examples below) |
| `/v3/minecraft/**` | `X-API-Key` and `X-Modl-Plugin-Version` | protobuf (`application/x-protobuf`) | The plugin; `/v2` and `/v3` answer 400 `PLUGIN_VERSION_REQUIRED` without the version header |
| `/v1/public/**` | none | protobuf or JSON | Public website pages |
| `/v1/panel/**` | session cookie plus `X-Modl-Session-Key` | protobuf or JSON | The panel only |
| `/v1/health`, `/actuator/health` | none | JSON | Health checks |

## Keys

The owner finds the instance API key in Panel > Settings > General > Panel and creates server keys in Panel > Settings > General > Minecraft servers.

| Key | Made by | Can |
|---|---|---|
| Instance API key | generated on first start, or `MODL_API_KEY` | Everything under `/v1` to `/v3/minecraft` |
| Server key, "Standalone or proxy" | Add server | Same as the instance key; revocable on its own |
| Server key, "Behind a proxy" | Add server | Only what a backend server needs: startup, the version check, its own anticheat reports (normal priority, no tags or chat, a replay only of the reported player) with their evidence, replay and voice clip upload, live voice, and confirming a due stat wipe. Anything else answers 403 `SERVER_KEY_SCOPE`. |

- Server keys start with `msk_`, are shown once, stored only as a hash, and can be revoked. At most 256; names are 1 to 64 letters, digits, `.`, `_`, or `-`.
- A full key can act as the console or as any staff member and read all player data. Give each script its own "Standalone or proxy" key so you can revoke it alone.

## Acting as a staff member

Writes (punishments, pardons, notes, evidence, duration, ticket links, report resolution) must name exactly one issuer:

- `"issuerId": "<staff id>"`: checked against that staff member's role permissions (403 if missing). Staff ids come from `GET /v1/minecraft/staff/permissions` (`data.staff[].staffId`; only staff with a linked Minecraft account are listed).
- `"console": true`: no permission check. A punishment is always shown as issued by Console. Pardons, notes, evidence, and other changes are recorded as `issuerName`, or Console without one.

Neither or both: 400 `MINECRAFT_ISSUER_REQUIRED`.

Staff role changes (`PATCH /v1/minecraft/staff/<id>/role`) and role permission changes (`PATCH /v1/minecraft/roles/<id>/permissions`) name the issuer the same way, but only a staff member with staff or role management can make them; `"console": true` is refused with 403.

## Examples

```bash
PANEL=https://panel.example.com
KEY='<key>'
```

Look up a player by name or UUID (`queryMojang`, default true, asks Mojang for unknown names):

```bash
curl -s -X POST "$PANEL/v1/minecraft/players/lookup" -H "X-API-Key: $KEY" \
  -H 'Content-Type: application/json' -d '{"query":"Steve","queryMojang":false}'
```

Full profile and punishments:

```bash
curl -s "$PANEL/v1/minecraft/players/<uuid>" -H "X-API-Key: $KEY"
curl -s "$PANEL/v1/minecraft/players/<uuid>/punishments?page=1&limit=20" -H "X-API-Key: $KEY"
```

Ban for one day (`type_ordinal` from [Permissions](Permissions#punishment-types); `duration` in milliseconds, omitted = permanent for fixed types, the configured duration for others; the player must have joined once). A linked ban (type 4) names its parent in `data.linkedBanId` and, without `duration`, gets the time the parent has left; send 0 for permanent. `data.silent` (`true` or `false`) says whether it is announced; without it, the punishment follows the [silent settings](Permissions#punishment-types), so a linked or security ban is silent unless you changed its type:

```bash
curl -s -X POST "$PANEL/v1/minecraft/punishments/dynamic" -H "X-API-Key: $KEY" -H 'Content-Type: application/json' \
  -d '{"targetUuid":"<uuid>","type_ordinal":2,"reason":"Cheating","duration":86400000,"console":true}'
```

Pardon a punishment, or all bans of a player (`punishmentType`: `ban`, `mute`, or omitted for everything):

```bash
curl -s -X POST "$PANEL/v1/minecraft/punishments/<punishment id>/pardon" -H "X-API-Key: $KEY" \
  -H 'Content-Type: application/json' -d '{"console":true,"reason":"Appeal accepted"}'
curl -s -X POST "$PANEL/v1/minecraft/players/pardon" -H "X-API-Key: $KEY" \
  -H 'Content-Type: application/json' -d '{"playerName":"Steve","punishmentType":"ban","console":true}'
```

Add a note or a warning (`kind`: `NOTE` or `WARNING`):

```bash
curl -s -X POST "$PANEL/v1/minecraft/players/<uuid>/notes" -H "X-API-Key: $KEY" \
  -H 'Content-Type: application/json' -d '{"text":"Watch for x-ray","kind":"NOTE","console":true}'
```

A text of only spaces is refused. With a staff issuer, notes and warnings count toward that staff member's limit per minute (20 by default); over it the answer is 429 with `STAFF_NOTE_LIMIT_REACHED`.

## Endpoints worth using

| Method and path | Returns |
|---|---|
| `POST /v1/minecraft/players/lookup` | Player summary |
| `GET /v1/minecraft/players/by-name?username=<name>` | Player |
| `GET /v1/minecraft/players/<uuid>` | Profile with punishments and notes |
| `GET /v1/minecraft/players/<uuid>/punishments` `/notes` | Pages: `page`, `limit` (1 to 100, default 7) |
| `GET /v1/minecraft/players/<uuid>/linked-accounts` | All linked accounts, or a page when both `page` and `limit` (1 to 100) are given |
| `GET /v1/minecraft/players/<uuid>/chat-logs` `/command-logs` | `limit` up to 500 (default 200) |
| `GET /v1/minecraft/players/online` | Online players, pages of up to 500 (`limit`); pass `nextCursor` back as `cursor` while it is present |
| `GET /v1/minecraft/punishments/types` | Types with ordinals |
| `GET /v1/minecraft/punishments/<id>` | One punishment |
| `GET /v1/minecraft/punishments/recent?hours=48` | Up to 100 recent punishments, 1 to 8760 hours |
| `POST /v1/minecraft/punishments/dynamic` | Create; returns `punishmentId` |
| `POST /v1/minecraft/punishments/<id>/pardon` `/note` `/evidence` `/duration` `/toggle` | Modify, each with an issuer. Pardon: `reason`, `expectedType` (both optional). Note: `note`. Evidence: `evidenceUrl`. Duration: `newDuration` (milliseconds, 0 = permanent, required). Toggle: `option` (`ALT_BLOCKING`, `STAT_WIPE`, or `VOICE` for a mute) and `enabled` |
| `POST /v1/minecraft/players/pardon` | Pardon by player name |
| `POST /v1/minecraft/players/<uuid>/notes` | Note or warning |
| `GET /v1/minecraft/tickets?status=&type=&limit=50` | Tickets (limit up to 100) |
| `GET /v1/minecraft/tickets/<id>` | One ticket |
| `POST /v1/minecraft/tickets` | Create (`creatorUuid`, `type` such as `support`, `bug`, `player`, `chat`, `subject`, `description`, optional `replayUrl`: a replay of this panel is attached when it shows the reported player, and a web link that names no replay of this panel is kept as a staff note, except from a behind-proxy key); returns `ticketId`, `publicUrl` |
| `GET /v1/minecraft/staff/permissions` | Linked staff with ids, roles, and permissions |
| `GET /v1/minecraft/dashboard/stats` | Counts for a status display |
| `GET /v1/health` | `{"status":"ok","timestamp":<epoch ms>}`, or 503 with `"status":"down"` when the public port stopped taking connections |

Do not call `/players/login-check`, `/players/join`, `/players/disconnect`, `/players/sync`, `/punishments/acknowledge`, or `/v2/minecraft/startup`: they change how the panel sees online players and enforcement.

## Responses and errors

Success bodies carry `"status": 200` and the data. Errors (those with 401, 408, 413, 415, or 429, and `OVERLOADED`, also carry `"success": false`):

```json
{"status":403,"error":"You do not have permission to do this","message":"You do not have permission to do this","code":"PERMISSION_DENIED"}
```

| Status | Code | Meaning |
|---|---|---|
| 400 | `INVALID_ARGUMENT`, `MINECRAFT_ISSUER_REQUIRED`, `PLAYER_NOTE_KIND_REQUIRED`, `PLUGIN_VERSION_REQUIRED` | Bad input; an invalid body lists its fields in `fieldViolations`, and so does a ticket or appeal whose answers do not fit its form. `PLUGIN_VERSION_REQUIRED` only on `/v2` and `/v3` |
| 401 | `UNAUTHENTICATED` | Missing, wrong, or revoked key |
| 403 | `PERMISSION_DENIED`, `SERVER_KEY_SCOPE`, `RECORD_VERIFICATION_REQUIRED` | Issuer lacks the permission, key scope, or (public ticket routes) the visitor has not confirmed their email |
| 404 | `NOT_FOUND` | Player, record, or endpoint not found |
| 409 | `CONFLICT`, `VERSION_MISMATCH` | Conflict; `VERSION_MISMATCH` only when you send `X-Modl-Plugin-Version` (do not) |
| 408 | `REQUEST_TIMEOUT` | The body arrived too slowly. It gets 20 seconds, plus 1 second for every 32 KiB already received |
| 413 | `PAYLOAD_TOO_LARGE` | The body is too large or holds too many JSON values. Minecraft routes take 2 MiB and 50,000 values, public routes 64 KiB and 1,000 values, and creating a ticket or appeal there 1 MiB and 5,000 values |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Send JSON, not a form |
| 429 | `RATE_LIMITED` | Wait `Retry-After` seconds (`retryAfterSeconds` in the body) |
| 503 | `OVERLOADED`, `DATABASE_BUSY`, `DATABASE_UNAVAILABLE`, `DATABASE_DISK_FULL`, `DATABASE_MOVING`, `UPDATE_STARTING`, `MOJANG_UNAVAILABLE` | Retry later, after `Retry-After` when it is sent; `OVERLOADED`: too many requests run at once; `MOJANG_UNAVAILABLE`: Mojang could not be asked about an unknown player |

Branch on `code`, never on the message.

## Rate limits

Minecraft routes count per key, so a script with its own key has its own budget. Before the key check, one client address may send 30,000 requests per minute and at most 1,000 with a wrong key; beyond that it gets 429, even with a valid key.

| Routes | Limit |
|---|---|
| `/v1`, `/v2`, `/v3` `minecraft` | 6000 per minute per key |
| `/v3/minecraft/players/login-check`, `/v3/minecraft/players/join` | 20000 per minute per key |
| `/v1/minecraft/panel/**` | 300 per minute per key |
| `/v1/public/**` | 60 per minute per address (ticket creation 2, other ticket writes 10, uploads and evidence upload links 30) |

`X-RateLimit-Remaining` shows what is left.

## Realtime

The websocket at `/v1/realtime/ws` is for the plugin and the panel only, and refuses browsers on any other website with 403. For notifications use Discord webhooks (Settings > General > Webhooks).

## Stability

- Routes and fields may change in any release, including patch releases. Pin scripts to a modl version and test after updating.
- Unknown JSON fields are ignored on input; read only the fields you need.
