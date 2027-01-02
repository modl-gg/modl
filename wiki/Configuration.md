# Configuration

Where each setting lives. A value set in `connection.yml` or an environment variable is fixed, and the panel shows it read-only.

| Kind | Plugin with built-in panel | Separate panel (Docker, jar) | Panel |
|---|---|---|---|
| Panel URL | `embedded.public-url` | `MODL_PUBLIC_URL` | Settings > General > Panel |
| Cloudflare Tunnel | `embedded.tunnel` | `MODL_TUNNEL`, `MODL_TUNNEL_TOKEN` | |
| Server name | | `MODL_SERVER_NAME` | Settings > General > Panel |
| Owner email | `embedded.admin-email` | `MODL_ADMIN_EMAIL` | |
| API key | | `MODL_API_KEY` | Settings > General > Panel |
| Email | `embedded.smtp` | `MODL_SMTP_*` | Settings > General > Email |
| AI | `embedded.ai` | `MODL_AI_*` | Settings > Tickets > AI moderation |
| Transcription | `embedded.transcription` | `MODL_TRANSCRIPTION_*` | Settings > Moderation > Transcription |
| Live screening | `embedded.screening` | `MODL_SCREENING_*` | Settings > Moderation > Live moderation |
| Database | `embedded.database` | `MODL_DATABASE_*` | Settings > System > Storage > Database |
| Release mirror | `embedded.download-url` | `MODL_UPDATE_BASE_URL` | |
| Upload storage, S3, upload limits, backups | | `MODL_STORAGE`, `MODL_S3_*`, `MODL_MAX_*`, `MODL_BACKUP_*` | Settings > System > Storage |
| IP history, notifications, log, replay, and file retention | | `MODL_IP_HISTORY_DAYS`, `MODL_NOTIFICATION_EXPIRY_DAYS` | Settings > System > Storage > Retention |
| IP lookups, shared address limit | | | Settings > Moderation > Player addresses |
| Everything else | defaults below | environment variables | |

The built-in panel ignores environment variables except the switches named at the end of [Environment variables](#environment-variables). `config.yml` `server.name` only names that Minecraft server in logs and staff lists. In-game behavior is in the [Plugin Files](Plugin-Files).

## connection.yml

`plugins/modl/connection.yml` on every server and proxy (`config/modl/connection.yml` on Fabric, NeoForge, and Forge), created on the first start. Restart after editing.

```yaml
mode: embedded               # embedded, remote, or behind-proxy

embedded:                    # only for mode: embedded
  port: 8080
  bind-address: "0.0.0.0"
  public-url: ""             # e.g. https://panel.example.com
  admin-email: ""            # claims the panel for this email
  trust-proxy-headers: false # true only behind a reverse proxy or tunnel
  trusted-proxy: "private"   # private, or loopback for a proxy or tunnel agent on this machine
  download-url: ""           # mirror of the modl GitHub releases; empty uses GitHub
  database:                  # empty url = built-in SQLite
    url: ""                  # jdbc:mysql://, jdbc:mariadb://, or jdbc:postgresql://, no credentials
    username: ""
    password: ""
    sqlite-native-dir: ""    # only when plugins/modl/data is mounted noexec
  ai:
    provider: ""             # see AI Moderation
    api-key: ""
    model: ""
    base-url: ""
  transcription:
    provider: ""             # see Transcription
    api-key: ""
    model: ""
    base-url: ""
  screening:
    kind: ""                 # moderation-api, ai-model, or guard-model
    api-key: ""
    model: ""                # model id for ai-model or guard-model
    base-url: ""             # guard model address (OpenAI-compatible)
  smtp:
    host: ""
    port: 587
    username: ""
    password: ""
    from: ""
    starttls: true
  tunnel:                    # Cloudflare Tunnel, see Panel Port and Tunnels
    provider: ""             # cloudflare, or empty for none
    token: ""                # tunnel token from the Cloudflare dashboard

remote:                      # for mode: remote and behind-proxy
  url: "http://localhost:8080"
  api-key: ""                # remote: API key or "Standalone or proxy" key; behind-proxy: a "Behind a proxy" key
```

| Mode | Valid on | Notes |
|---|---|---|
| `embedded` | Paper, Folia, Spigot, Velocity, BungeeCord, Fabric, NeoForge, Forge | Needs Java 21 |
| `remote` | all | Fails closed (no joins) until it connects |
| `behind-proxy` | Paper, Folia, Spigot behind a proxy; Fabric, NeoForge, Forge behind Velocity ([Fabric](Fabric#behind-velocity), [NeoForge and Forge](NeoForge-and-Forge#behind-velocity)) | Players can join while it is offline; the proxy enforces |

A fresh Paper, Folia, or Spigot server with proxy forwarding enabled, or a fresh Fabric, NeoForge, or Forge server with a forwarding mod, creates the file with `mode: behind-proxy`. A server upgraded from the modl.gg plugin converts `boot.yml` into this file (kept as `boot.yml.old`) and starts with an empty panel.

`MODL_API_URL` or `-Dmodl.api.url` on a server overrides `remote.url`.

`embedded.download-url` is a mirror with the GitHub release layout (`download/v<version>/<file>` and `latest/download/modl-release.json`) for the first panel download, Update now, update checks, and the plugin or mod updates of this server, in every mode ([Updating](Updating#servers-without-github-access)). `MODL_UPDATE_BASE_URL` wins over it. Plain `http` works only for a mirror you set; files are checked against the plugin jar or the signed release either way.

## Environment variables

For `modl-server.jar` and Docker, in `.env` in the working directory or in the environment; `.env` wins over the environment. In `.env`, put a value with `$`, `#`, quotes, or spaces in single quotes. Empty values count as unset. `MODL_MAX_UPLOAD_MB`, `MODL_MAX_STORAGE_GB`, and `MODL_MAX_VISITOR_GB` (Settings > System > Storage), `MODL_BACKUP_KEEP` and `MODL_BACKUP_HOUR` (Settings > System > Storage > Database), and `MODL_IP_HISTORY_DAYS` and `MODL_NOTIFICATION_EXPIRY_DAYS` (Settings > System > Storage > Retention) are also panel settings; a variable that is set wins and locks its field. `MODL_STORAGE` fixes the whole storage backend; `MODL_S3_*` apply only with it. Files uploaded under it stay in that storage when it is removed ([Database and Storage](Database-and-Storage#s3-compatible-storage)).

| Variable | Default | Meaning |
|---|---|---|
| `MODL_PUBLIC_URL` | | Panel address used in links. Fixed when set. |
| `MODL_PORT` | `8080` | HTTP port. With Docker, the published host port. |
| `MODL_BIND_ADDRESS` | `0.0.0.0` (`127.0.0.1` with the tunnel) | Listen address. |
| `MODL_TUNNEL` | | `cloudflare` runs the [built-in Cloudflare Tunnel](Panel-Port-and-Tunnels#built-in-cloudflare-tunnel). Needs an `https://` `MODL_PUBLIC_URL`. |
| `MODL_TUNNEL_TOKEN` | | Tunnel token from the Cloudflare dashboard. Never shown or logged. |
| `MODL_ADMIN_EMAIL` | | Owner email. Changing it moves ownership and signs the old owner out. |
| `MODL_SERVER_NAME` | `Minecraft Server` until setup | Server name. Fixed when set. |
| `MODL_API_KEY` | generated | Instance API key, 32 to 255 characters. Fixed when set. Removing it keeps that key until you regenerate it in the panel. |
| `MODL_TRUST_PROXY_HEADERS` | `false` (`true` with the tunnel) | Trust `X-Forwarded-*` from a reverse proxy or tunnel. |
| `MODL_TRUSTED_PROXY` | `private` (`loopback` with the tunnel) | Who may send them: `private` (loopback, private, link-local, and carrier-grade NAT addresses) or `loopback` ([Panel Port and Tunnels](Panel-Port-and-Tunnels)). |
| `MODL_DATA_DIR` | `./data` | Database, uploads, backups, update, and temporary files. |
| `MODL_SETUP_CODE_FILE` | `<data>/setup-code.txt` | Where the setup code is saved. A code file modl saved at an earlier location is removed. |
| `MODL_BACKUP_KEEP` | `7` | Nightly SQLite backups kept, 1 to 365. |
| `MODL_BACKUP_HOUR` | `4` | Hour of the nightly backup, 0 to 23, server time zone. |
| `MODL_DATABASE_URL` | | External database JDBC URL, no credentials. Wins over the database chosen in the panel. Empty = the panel's choice, else SQLite. |
| `MODL_DATABASE_USERNAME` | | External database user. |
| `MODL_DATABASE_PASSWORD` | | External database password. |
| `MODL_DATABASE_POOL_SIZE` | `10` | Connections, 1 to 100. |
| `MODL_SQLITE_NATIVE_DIR` | `<data>/tmp/sqlite` | Where the SQLite native library is unpacked. |
| `MODL_DATABASE_REOPEN` | | The move id from a `this database was moved to` refusal: lets modl use that database again ([Troubleshooting](Troubleshooting)). |
| `MODL_IP_HISTORY_DAYS` | `365` | Days an IP is kept after last seen, 1 to 3650. |
| `MODL_NOTIFICATION_EXPIRY_DAYS` | `90` | Days an undelivered player notification is kept, 1 to 3650. |
| `MODL_SMTP_HOST` | | SMTP server. Overrides the panel's email settings. |
| `MODL_SMTP_PORT` | `587` | 1 to 65535. 465 uses implicit TLS. |
| `MODL_SMTP_USERNAME` | | |
| `MODL_SMTP_PASSWORD` | | |
| `MODL_SMTP_FROM` | | Sender, a plain email address. Required unless the username is an email address. modl refuses to start with an invalid port or sender. |
| `MODL_SMTP_STARTTLS` | `true` | Ignored on port 465. |
| `MODL_AI_PROVIDER` | | [AI Moderation](AI-Moderation) provider id. Each variable fixes its field; a key also fixes the provider and base URL. |
| `MODL_AI_API_KEY` | | |
| `MODL_AI_MODEL` | | Model id at the provider. |
| `MODL_AI_BASE_URL` | | Override the provider address. |
| `MODL_GEMINI_API_KEY` | | Gemini key, used when `MODL_AI_API_KEY` is empty and the provider is empty or `gemini`. |
| `MODL_TRANSCRIPTION_PROVIDER` | | [Transcription](Transcription) provider id. Each variable fixes its field; a key also fixes the provider and base URL. |
| `MODL_TRANSCRIPTION_API_KEY` | | |
| `MODL_TRANSCRIPTION_MODEL` | | Model id at the provider. |
| `MODL_TRANSCRIPTION_BASE_URL` | | Override the provider address. |
| `MODL_SCREENING_KIND` | | Live chat screening: `moderation-api` (OpenAI moderation), `ai-model` (the provider and key of `MODL_AI_*`, set only the kind and model), or `guard-model` (an OpenAI-compatible guard model). Each variable fixes its field; a key also fixes the kind and base URL. |
| `MODL_SCREENING_API_KEY` | | |
| `MODL_SCREENING_MODEL` | | Model id for `ai-model` or `guard-model`. |
| `MODL_SCREENING_BASE_URL` | | Guard model address, or another moderation endpoint. |
| `MODL_STORAGE` | `local` | `local` or `s3`. |
| `MODL_S3_ENDPOINT` | AWS | S3 endpoint URL. |
| `MODL_S3_REGION` | `us-east-1` | |
| `MODL_S3_BUCKET` | | Required with `s3`. |
| `MODL_S3_ACCESS_KEY` | | Required with `s3`. |
| `MODL_S3_SECRET_KEY` | | Required with `s3`. |
| `MODL_S3_PUBLIC_URL` | endpoint/bucket | Public base URL of the bucket. Browsers load files from it without keys, so it must allow anonymous reads except under `modl_instance/replays/` and `modl_instance/voice/` ([Database and Storage](Database-and-Storage#s3-compatible-storage)). |
| `MODL_MAX_UPLOAD_MB` | `100` | Largest single upload, 1 to 10240. |
| `MODL_IMPORT_MAX_UPLOAD_MB` | `500` | Largest import file from another plugin. |
| `MODL_MAX_STORAGE_GB` | `0` | Total upload storage, `0` = no limit. Set it on hosts with a disk quota. |
| `MODL_MAX_VISITOR_GB` | `10` | Space for all files visitors attach to tickets and appeals, `0` = no limit. |
| `MODL_STORAGE_UNATTACHED_UPLOAD_TTL` | `PT24H` | How long an upload never submitted, or an article file no article uses any more, is kept (ISO 8601, `PT1H` to `P30D`). |
| `MODL_UPDATE_CHECK` | panel setting | `false` sends no update request. |
| `MODL_PRE_UPDATE_BACKUP` | `true` | `false` skips the backup before an update. |
| `MODL_ALLOW_DOWNGRADE` | `false` | Let an older modl start on a database a newer one used, when the schema did not change. |
| `MODL_UPDATE_BASE_URL` | GitHub releases | Release mirror with the GitHub release layout. A Minecraft server reads it from its own environment ([Updating](Updating#servers-without-github-access)). |
| `MODL_UPDATE_API_URL` | GitHub API | Release list mirror. |
| `MODL_SERVER_JAVA_OPTIONS` | | Extra Java options for the server JVM of a jar start ([Updating](Updating)). Read from the process environment, not from `.env`. With Docker use `JAVA_TOOL_OPTIONS`. |
| `MODL_IMAGE_TAG` | `3.0` | Docker only: image tag. To update, set the `<version>@sha256:<digest>` the panel shows ([Updating](Updating)). |
| `MODL_MEMORY_LIMIT` | no limit | Docker only: container memory limit, such as `2g`. |
| `TZ` | `UTC` | Docker only: container time zone. |

The switches `MODL_UPDATE_CHECK`, `MODL_PRE_UPDATE_BACKUP`, `MODL_ALLOW_DOWNGRADE`, `MODL_UPDATE_BASE_URL`, `MODL_UPDATE_API_URL`, and `MODL_DATABASE_REOPEN` also reach the built-in panel as environment variables or `-D` properties of the Minecraft server. `update_checker.enabled: false` in `config.yml` turns checks and the server's own updates off there.

The plugin and Docker set `MODL_LOG_DIR`, `MODL_INTERNAL_API_KEY`, `MODL_GAME_HOST_PORT_HINT`, and `MODL_DEPLOYMENT` themselves; do not set them.

## Player addresses

Settings > Moderation > Player addresses (owner only) sets the IP lookup used for alt detection and VPN checks. Nothing is preselected.

| Lookup | Notes |
|---|---|
| Off | Player IPs never leave the panel. |
| proxycheck.io without a key | 100 new addresses a day per server address; then new addresses stay unknown until UTC midnight. |
| proxycheck.io, vpnapi.io, IPHub, ipapi.is, or VPNDetection with a key | The Test button checks a key with `1.1.1.1`; it cannot confirm a proxycheck.io key, which answers unknown keys like keyless queries. |

The panel sends each address once and refreshes it after 30 days.

Accounts are linked by shared public addresses. Private, loopback, carrier-grade NAT, and VPN addresses never link, and an address used by more accounts than the shared address limit (default 10), such as a school or dorm, is skipped and marked in the player's Accounts tab. The panel warns that real IPs are hidden only when at least 90% of the most recent players of the last 7 days (20 or more) come from such addresses. An alt-blocking ban follows only accounts that share an address the provider reported as not a VPN, checked whenever the ban is enforced; with lookups off, or for an address still unknown, it does not follow them.
