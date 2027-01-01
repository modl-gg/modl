# Separate Panel

Run the panel with Docker or the jar, then point your servers at it. Big networks should run the panel separately, so it never shares memory with the proxy. Settings are environment variables in `.env` ([Configuration](Configuration#environment-variables)).

## Docker

1. Download `docker-compose.yml` and `modl.env.example` from the [releases page](https://github.com/modl-gg/modl/releases) into one folder, and rename `modl.env.example` to `.env`.
2. Edit `.env`: `MODL_PORT` (host port, default 8080), and `MODL_PUBLIC_URL` if the panel has a domain. Domain on Cloudflare? Use the [built-in Cloudflare Tunnel](Panel-Port-and-Tunnels#built-in-cloudflare-tunnel) (no open port): set `MODL_TUNNEL` and `MODL_TUNNEL_TOKEN` too.
3. Start it and read the setup code:
   ```bash
   docker compose up -d
   docker compose logs modl
   ```
   The code is also in the volume: `docker compose exec modl cat /data/setup-code.txt`.
4. Continue with [First Run](First-Run).

| Item | Value |
|---|---|
| Image | `ghcr.io/modl-gg/modl:${MODL_IMAGE_TAG:-3.0}`, following the 3.0 patch releases ([Updating](Updating)) |
| Data | volume `modl-data` at `/data` (database, uploads, backups) |
| User | uid 1001 |
| Health check | `GET /actuator/health` |
| Restart policy | `unless-stopped`; moving the database in the panel relies on it ([Database and Storage](Database-and-Storage#moving-in-the-panel)) |
| Out of memory | modl stops and Docker starts it again |
| Logs | 3 files of 10 MB |
| Time zone | `TZ` in `.env`, default UTC; sets the nightly backup hour |
| Memory | `MODL_MEMORY_LIMIT` in `.env`, such as `2g`, unset by default; Java takes up to 75% of it |
| Host access | `host.docker.internal` reaches the host, also on Linux |

Build the image from source: clone the repository, then `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build`.

## Java

1. Download `modl-server-<version>.jar` and put it in its own folder.
2. Download `modl.env.example` from the same release, save it as `.env` in that folder, and edit it.
3. Run it from that folder:
   ```bash
   java -jar modl-server-<version>.jar
   ```
4. Open the `/setup` address it prints ([First Run](First-Run)). The code is also in `data/setup-code.txt`.

If modl runs out of memory, it starts again by itself after 10 seconds, at most 3 times an hour.

Data goes to `./data` (`MODL_DATA_DIR`). To run it under a service manager such as systemd, save the jar without its version as `/opt/modl/modl-server.jar`, put `.env` beside it, and create the user `modl` that owns the folder:

```ini
[Unit]
Description=modl
After=network-online.target

[Service]
User=modl
WorkingDirectory=/opt/modl
ExecStart=/usr/bin/java -Xmx2G -jar /opt/modl/modl-server.jar
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

## Connect servers

On each standalone server or proxy:

1. In Settings > General > Minecraft servers > Add server, choose Standalone or proxy and download `connection.yml`. The instance API key in Settings > General > Panel also works.
2. Save it as `plugins/modl/connection.yml` and restart:
   ```yaml
   mode: remote

   remote:
     url: "https://panel.example.com"
     api-key: "<key>"
   ```
3. Paper, Folia, and Spigot servers still need PacketEvents. On Fabric, NeoForge, and Forge the file is `config/modl/connection.yml`.

Servers behind a proxy use `behind-proxy` instead ([Proxy Network](Proxy-Network)). While the panel is unreachable, a `remote` server keeps retrying and refuses logins.

These keys are full trust ([API](API#keys)); keep them on your own servers. For a domain and HTTPS, see [HTTPS and Reverse Proxy](HTTPS-and-Reverse-Proxy).
