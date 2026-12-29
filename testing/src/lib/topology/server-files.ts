import { existsSync, mkdirSync, readdirSync, rmSync } from "node:fs";
import { basename, join } from "node:path";
import { patchYamlFile, renderVelocityToml, writeProperties, type ProxyBackend, type YamlPatches } from "../server/config-files";
import { readJarEntry } from "../jar";
import { replaceSharedFile, replaceSharedFiles } from "../docker/shared-files";
import { embeddedArchiveName, productVersion, requireEmbeddedArchive } from "../product";
import type { BungeeCordSettingFile, WorldProperties } from "../server/paper";
import { writeText } from "../util";
import type { PluginResources } from "./types";

const PLUGINS_FOLDER = "plugins";

export const MODL_FOLDER = join(PLUGINS_FOLDER, "modl");

export const MODS_FOLDER = "mods";

export const MOD_MODL_FOLDER = join("config", "modl");

export function isModServer(serverDir: string): boolean {
  return existsSync(join(serverDir, MODS_FOLDER));
}

export function modlFolderOf(serverDir: string): string {
  return isModServer(serverDir) ? MOD_MODL_FOLDER : MODL_FOLDER;
}

export function modlDir(serverDir: string): string {
  return join(serverDir, modlFolderOf(serverDir));
}

export function pluginLibraryDir(serverDir: string): string {
  return join(modlDir(serverDir), "lib");
}

export function embeddedServerDir(serverDir: string): string {
  return join(modlDir(serverDir), "server");
}

export function embeddedArchiveFile(serverDir: string, version: string): string {
  return join(embeddedServerDir(serverDir), embeddedArchiveName(version));
}

export function downloadedArchiveFile(serverDir: string, version: string): string {
  return join(modlDir(serverDir), "data", "updates", "versions", version, embeddedArchiveName(version));
}

const EMBEDDED_ARCHIVE = /^modl-embedded-.+\.zip$/;

export function removeEmbeddedArchives(serverDir: string): void {
  const dir = embeddedServerDir(serverDir);
  if (!existsSync(dir)) return;
  for (const file of readdirSync(dir)) {
    if (EMBEDDED_ARCHIVE.test(file)) rmSync(join(dir, file), { force: true });
  }
}

export async function installEmbeddedServer(serverDir: string, downloadsFromMirror: boolean): Promise<void> {
  removeEmbeddedArchives(serverDir);
  if (downloadsFromMirror) return;
  mkdirSync(embeddedServerDir(serverDir), { recursive: true });
  await replaceSharedFile(requireEmbeddedArchive(), embeddedArchiveFile(serverDir, productVersion()));
}

export function connectionFile(serverDir: string): string {
  return join(modlDir(serverDir), "connection.yml");
}

async function packagedResource(pluginJar: string, entry: string): Promise<string> {
  const content = await readJarEntry(pluginJar, entry);
  if (content === null) throw new Error(`${pluginJar} has no ${entry}; rebuild the plugin with ./gradlew dist`);
  return content;
}

export async function loadPluginResources(pluginJar: string): Promise<PluginResources> {
  const [connection, config, serverFeatures] = await Promise.all([
    packagedResource(pluginJar, "connection.yml"),
    packagedResource(pluginJar, "config.yml"),
    packagedResource(pluginJar, "server-features.yml"),
  ]);
  return { connection, config, serverFeatures };
}

export function writeConnection(serverDir: string, seed: string, patches: YamlPatches): void {
  patchYamlFile(connectionFile(serverDir), patches, seed);
}

export function patchConnection(serverDir: string, patches: YamlPatches): void {
  const file = connectionFile(serverDir);
  if (!existsSync(file)) throw new Error(`${file} does not exist yet; the plugin writes it on its first start`);
  patchYamlFile(file, patches);
}

export function modlConfigFile(serverDir: string): string {
  return join(modlDir(serverDir), "config.yml");
}

export function writeModlConfig(serverDir: string, seed: string, patches: YamlPatches): void {
  patchYamlFile(modlConfigFile(serverDir), patches, seed);
}

export function writeServerFeatures(serverDir: string, seed: string, patches: YamlPatches): void {
  patchYamlFile(join(modlDir(serverDir), "server-features.yml"), patches, seed);
}

export function removeInstalledJars(serverDir: string): void {
  for (const folder of [join(serverDir, PLUGINS_FOLDER), join(serverDir, MODS_FOLDER)]) {
    if (!existsSync(folder)) continue;
    for (const file of readdirSync(folder)) {
      if (file.endsWith(".jar")) rmSync(join(folder, file), { force: true });
    }
  }
}

async function installJars(folder: string, jars: readonly string[]): Promise<void> {
  mkdirSync(folder, { recursive: true });
  await replaceSharedFiles(folder, jars.map((jar) => [jar, basename(jar)] as const));
}

const MODL_JAR_ENTRY = "gg/modl/update/release-keys.txt";

function jarFolder(serverDir: string): string {
  return join(serverDir, isModServer(serverDir) ? MODS_FOLDER : PLUGINS_FOLDER);
}

export async function installedModlJars(serverDir: string): Promise<string[]> {
  const folder = jarFolder(serverDir);
  const jars = readdirSync(folder).filter((file) => file.endsWith(".jar")).sort();
  const owned = await Promise.all(jars.map(async (file) => (await readJarEntry(join(folder, file), MODL_JAR_ENTRY)) !== null));
  return jars.filter((_, index) => owned[index] === true).map((file) => join(folder, file));
}

export function modlJarFile(serverDir: string, installedFrom: string): string {
  return join(jarFolder(serverDir), basename(installedFrom));
}

export async function installPlugins(serverDir: string, jars: readonly string[]): Promise<void> {
  await installJars(join(serverDir, PLUGINS_FOLDER), jars);
}

export async function installMods(serverDir: string, jars: readonly string[]): Promise<void> {
  await installJars(join(serverDir, MODS_FOLDER), jars);
}

export type ProxyForwarding = { kind: "none" } | { kind: "velocity"; secret: string } | { kind: "bungeecord" };

export interface ServerPropertiesFiles {
  rconPassword: string;
  forwarding: ProxyForwarding;
  motd: string;
  world: WorldProperties;
}

export interface PaperFiles extends ServerPropertiesFiles {
  bungeeCordSetting: BungeeCordSettingFile;
}

export function writeServerProperties(serverDir: string, files: ServerPropertiesFiles): void {
  mkdirSync(serverDir, { recursive: true });
  writeText(join(serverDir, "eula.txt"), "eula=true\n");
  writeProperties(join(serverDir, "server.properties"), {
    "online-mode": "false",
    "enforce-secure-profile": "false",
    "prevent-proxy-connections": "false",
    "server-ip": "",
    "server-port": "25565",
    "enable-rcon": "true",
    "rcon.port": "25575",
    "rcon.password": files.rconPassword,
    "broadcast-rcon-to-ops": "false",
    "broadcast-console-to-ops": "false",
    "enable-command-block": "true",
    ...files.world,
    "generate-structures": "false",
    "spawn-protection": "0",
    "view-distance": "4",
    "simulation-distance": "4",
    "sync-chunk-writes": "false",
    "max-players": "40",
    "allow-flight": "true",
    "white-list": "false",
    motd: files.motd,
  });
}

export function writePaperFiles(serverDir: string, files: PaperFiles): void {
  writeServerProperties(serverDir, files);
  patchYamlFile(join(serverDir, "bukkit.yml"), { "settings.connection-throttle": -1 });
  const bungeeCord = files.forwarding.kind === "bungeecord";
  patchYamlFile(join(serverDir, "spigot.yml"), { "settings.bungeecord": bungeeCord && files.bungeeCordSetting === "spigot.yml" });
  patchYamlFile(join(serverDir, "config", "paper-global.yml"), {
    "proxies.bungee-cord.enabled": bungeeCord && files.bungeeCordSetting === "paper-global.yml",
    "proxies.bungee-cord.online-mode": false,
    "proxies.velocity.enabled": files.forwarding.kind === "velocity",
    "proxies.velocity.online-mode": false,
    "proxies.velocity.secret": files.forwarding.kind === "velocity" ? files.forwarding.secret : "",
  });
}

const PROXY_READ_TIMEOUT_MS = 120_000;

export interface VelocityFiles {
  velocityJar: string;
  secret: string;
  backends: ProxyBackend[];
}

export async function writeVelocityFiles(serverDir: string, files: VelocityFiles): Promise<void> {
  mkdirSync(serverDir, { recursive: true });
  const defaults = await readJarEntry(files.velocityJar, "default-velocity.toml");
  if (!defaults) throw new Error(`${files.velocityJar} has no default-velocity.toml`);
  const toml = renderVelocityToml(
    defaults,
    {
      bind: '"0.0.0.0:25565"',
      motd: '"<gray>modl testing network"',
      "online-mode": "false",
      "force-key-authentication": "false",
      "player-info-forwarding-mode": '"modern"',
      "forwarding-secret-file": '"forwarding.secret"',
      "login-ratelimit": "0",
      "read-timeout": String(PROXY_READ_TIMEOUT_MS),
    },
    files.backends,
  );
  writeText(join(serverDir, "velocity.toml"), toml);
  writeText(join(serverDir, "forwarding.secret"), files.secret);
}

export interface BungeeFiles {
  backends: ProxyBackend[];
}

export function writeBungeeFiles(serverDir: string, files: BungeeFiles): void {
  mkdirSync(serverDir, { recursive: true });
  const servers = Object.fromEntries(
    files.backends.map((backend) => [backend.name, { motd: `modl ${backend.name}`, address: backend.address, restricted: false }]),
  );
  patchYamlFile(join(serverDir, "config.yml"), {
    listeners: [
      {
        host: "0.0.0.0:25565",
        query_port: 25577,
        query_enabled: false,
        motd: "&7modl testing network",
        max_players: 40,
        tab_list: "GLOBAL_PING",
        tab_size: 60,
        forced_hosts: {},
        priorities: files.backends.map((backend) => backend.name),
        force_default_server: false,
        bind_local_address: true,
        ping_passthrough: false,
        proxy_protocol: false,
      },
    ],
    servers,
    ip_forward: true,
    online_mode: false,
    enforce_secure_profile: false,
    connection_throttle: -1,
    timeout: PROXY_READ_TIMEOUT_MS,
    log_pings: false,
    log_commands: false,
    prevent_proxy_connections: false,
    groups: {},
  });
}

export function hasConnectionFile(serverDir: string): boolean {
  return existsSync(connectionFile(serverDir));
}
