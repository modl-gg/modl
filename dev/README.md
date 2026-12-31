# Local development

From the repository root, in two terminals:

```bash
dev/server.sh
dev/panel.sh
```

- `dev/server.sh`: `./gradlew :backend:bootRun -Pmodl.skipPanel=true -Pmodl.skipMods=true` on port 18080, SQLite and uploads in `dev/.data/`. Extra arguments go to Gradle.
- `dev/panel.sh`: Vite on http://localhost:3000, proxying `/v1` (HTTP and websocket) to the backend. Runs `npm ci` when `node_modules` is missing or older than `package-lock.json`.

Open http://localhost:3000. The backend log prints the setup code and the `/setup` address; the code is also in `dev/.data/setup-code.txt`. Login codes go to the backend log until email is set up.

| Variable | Default | Script |
|---|---|---|
| `MODL_PORT` | `18080` | `server.sh` |
| `MODL_DATA_DIR` | `dev/.data` | `server.sh` |
| `MODL_PUBLIC_URL` | `http://localhost:3000` | `server.sh` |
| `MODL_DATABASE_URL`, `MODL_DATABASE_USERNAME`, `MODL_DATABASE_PASSWORD` | unset (SQLite) | `server.sh` |
| `MODL_DEV_BACKEND_PORT` | `18080` | `panel.sh`; must match the backend port |

`bootRun` runs in `backend/`, and a `.env` there overrides the environment, so remove any `backend/.env`.

Reset with `rm -rf dev/.data`. A `dev/.data` from before the SQL storage, or before uploads had `.meta` files, needs this reset.

## Building from source

You need these installed side by side. Gradle finds installed JDKs and does not download one.

- JDK 25 to run Gradle (`gradle/gradle-daemon-jvm.properties`; the Fabric build plugin needs it)
- JDK 21, the toolchain (`modl.serverJava` in `gradle.properties`)
- JDK 8, the oldest Java the plugin runs on (`modl.minecraftJava`; `./gradlew build` checks the chat rule engine on it)
- Node.js 24 or newer

From the repository root:

```bash
npm ci
./gradlew dist
```

This writes these files to `dist/`, for the version in `gradle.properties`:

- `modl-<version>.jar`
- `modl-embedded-<version>.zip`
- `modl-server-<version>.jar`
- `modl-fabric-<version>.jar`
- `modl-neoforge-<version>.jar`
- `modl-forge-<version>.jar`

`-Pmodl.skipMods=true` leaves out the Fabric, NeoForge, and Forge mods. A release needs them.

A plugin jar you built accepts only the `modl-embedded-<version>.zip` from the same build. Put that zip in `plugins/modl/server/` before the first start.

Docker image:

```bash
docker build -t modl-selfhost .
```

Or with Compose: `docker compose -f docker-compose.yml -f docker-compose.build.yml up -d --build`.

### Source code link

The panel links to the commit it was built from. In a fork, point it at your own repository.

| Variable | Default | Meaning |
|---|---|---|
| `MODL_SOURCE_COMMIT` | the git HEAD | The commit the link opens. Docker builds can't read git, so set it there. |
| `MODL_SOURCE_REPOSITORY` | `https://github.com/modl-gg/modl` | The repository URL. GitHub Actions builds pass their own repository. |

Set them in the environment for Gradle and Compose builds, and with `--build-arg` for `docker build`, such as `--build-arg MODL_SOURCE_COMMIT=$(git rev-parse HEAD)`.
