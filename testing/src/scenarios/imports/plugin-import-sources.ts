import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { ensureArtifact, type ArtifactId } from "../../lib/artifacts";
import { readJarEntry } from "../../lib/jar";
import { MariaDbSidecar } from "../../lib/docker/mariadb-sidecar";
import { MOD_LINE_NAMES, TOPOLOGY_NAMES, type LineName, type TopologyName } from "../../lib/environment/state";
import { offlineUuid } from "../../lib/util";
import { COVERAGE, type Coverage, type ScenarioContext } from "../framework/framework";

export const HOUR_MS = 3_600_000;
export const IP_BAN_REASON = "Alts";
const MUTE_HOURS = 2;
const MARIADB_DATABASE = "bans";
const MARIADB_USER = "advancedban";
const PAPER_TOPOLOGIES: readonly TopologyName[] = ["standalone", "remote"];

export type ProxyPlatform = "velocity" | "bungeecord";

export interface SeedNames {
  banned: string;
  muted: string;
  lifted: string;
}

export type IpBanExpectation = "alt-blocking" | "unattributed" | "unowned" | "none";

export type HistoryExpectation = "first-login" | "last-login" | "none";

export interface PluginJar {
  artifact: ArtifactId;
  zipEntry?: string;
  target: (pluginsDir: string) => string;
}

interface ProxyVariant {
  lines: readonly LineName[];
  unavailableOn?: Partial<Record<LineName, string>>;
  folders: readonly string[];
  jars: readonly PluginJar[];
  commands: SourcePlugin["commands"];
  answers?: RegExp;
  modlCommandsOff?: readonly string[];
  seededOn?: string;
  carried?: readonly string[];
}

export interface SourcePlugin {
  scenario: string;
  source: string;
  description: string;
  topologies: readonly TopologyName[];
  lines: readonly LineName[];
  coverage: Coverage;
  unavailableOn?: Partial<Record<LineName, string>>;
  proxies: Record<ProxyPlatform, ProxyVariant | string>;
  folders: readonly string[];
  jars: readonly PluginJar[];
  modlCommandsOff?: readonly string[];
  seededOn?: string;
  carried?: readonly string[];
  cleanupFiles?: readonly string[];
  runningDuringImport: boolean;
  prepare?: (t: ScenarioContext, pluginsDir: string) => Promise<void>;
  release?: (t: ScenarioContext) => Promise<void>;
  commands: (names: SeedNames, uuidOf: (name: string) => string) => string[];
  answers?: RegExp;
  writes?: (serverDir: string, names: SeedNames) => void;
  cleanupCommands?: (serverDir: string, names: SeedNames) => string[];
  settled?: (serverDir: string, names: SeedNames) => boolean;
  expects: {
    banReason: string;
    muteMillis: number | null;
    warnings: boolean;
    kicks: boolean;
    ipBans: IpBanExpectation;
    pardonIssuer: string | null;
    lifted: boolean;
    history: HistoryExpectation;
  };
}

function plainJar(artifact: ArtifactId, file: string): PluginJar {
  return { artifact, target: (pluginsDir) => join(pluginsDir, file) };
}

function notOnFolia(plugin: string): Partial<Record<LineName, string>> {
  return { folia: `${plugin} does not declare folia-supported in its plugin.yml, so Folia refuses to load it` };
}

const ADVANCEDBAN_ANSWERS = /AdvancedBan » \S+ was successfully (?:muted|warned|kicked|banned|unbanned)!/;

export const ADVANCEDBAN: SourcePlugin = {
  scenario: "advancedban-import",
  source: "advancedban",
  description: "the real AdvancedBan 2.3.0: punishments made with its commands on its HSQLDB arrive in modl after it is removed",
  topologies: TOPOLOGY_NAMES,
  lines: ["latest", "1.21", "legacy", "folia"],
  coverage: COVERAGE.onePerCorePlatform,
  unavailableOn: notOnFolia("AdvancedBan 2.3.0"),
  proxies: {
    velocity: "AdvancedBan 2.3.0 has no Velocity version (its jar declares only plugin.yml and bungee.yml), so it cannot run on the proxy that runs the core",
    bungeecord: {
      lines: ["latest", "1.21", "legacy", "folia"],
      folders: ["AdvancedBan"],
      jars: [plainJar("advancedban", "AdvancedBan-Bundle-2.3.0-RELEASE.jar")],
      commands: (names) => [
        `tempmute ${names.muted} ${MUTE_HOURS.toString()}h Spam`,
        `warn ${names.muted} Language`,
        `kick ${names.muted} AFK`,
        `ban ${names.lifted} Mistake`,
        `unban ${names.lifted}`,
        `ban ${names.banned} Cheating`,
        `ipban ${names.banned} ${IP_BAN_REASON}`,
      ],
      answers: ADVANCEDBAN_ANSWERS,
      modlCommandsOff: ["ban", "mute", "warn", "kick", "unban"],
    },
  },
  folders: ["AdvancedBan"],
  jars: [plainJar("advancedban", "AdvancedBan-Bundle-2.3.0-RELEASE.jar")],
  runningDuringImport: false,
  commands: (names) => [
    `advancedban:tempmute ${names.muted} ${MUTE_HOURS}h Spam`,
    `advancedban:warn ${names.muted} Language`,
    `advancedban:kick ${names.muted} AFK`,
    `advancedban:ban ${names.lifted} Mistake`,
    `advancedban:unban ${names.lifted}`,
    `advancedban:ban ${names.banned} Cheating`,
    `advancedban:ipban ${names.banned} ${IP_BAN_REASON}`,
  ],
  answers: ADVANCEDBAN_ANSWERS,
  expects: { banReason: "Cheating", muteMillis: MUTE_HOURS * HOUR_MS, warnings: true, kicks: true, ipBans: "alt-blocking", pardonIssuer: null, lifted: true, history: "none" },
};

function libertyBansJars(folder: string): PluginJar[] {
  return [
    plainJar("libertybans", "LibertyBans_Release-1.1.4.jar"),
    {
      artifact: "libertybansImplementation",
      target: (pluginsDir) => join(pluginsDir, folder, "internal", "libraries", "space.arim.libertybans.bans-download_1.1.4.jar"),
    },
  ];
}

const LIBERTYBANS_COMMANDS: SourcePlugin["commands"] = (names) => [
  `libertybans mute ${names.muted} ${MUTE_HOURS.toString()}h Spam`,
  `libertybans warn ${names.muted} Language`,
  `libertybans kick ${names.muted} AFK`,
  `libertybans ban ${names.lifted} Mistake`,
  `libertybans unban ${names.lifted}`,
  `libertybans ban ${names.banned} Cheating`,
  `libertybans ipban ${names.banned} ${IP_BAN_REASON}`,
];

const LIBERTYBANS_ANSWERS = /LibertyBans » (?:Muted|Warned|Kicked|Banned|Unbanned) /;

const LIBERTYBANS_ON_VELOCITY_4 = "LibertyBans 1.1.4 does not start on Velocity 4 (NoSuchMethodError TextComponent.ofChildren: the Adventure version of Velocity 4 removed it); it runs on Velocity 3, the 1.21 line";

export const LIBERTYBANS: SourcePlugin = {
  scenario: "libertybans-import",
  source: "libertybans",
  description: "the real LibertyBans 1.1.4: punishments made with its commands arrive in modl, read through its own connection while it runs",
  topologies: TOPOLOGY_NAMES,
  lines: ["latest", "1.21", "folia"],
  coverage: COVERAGE.onePerCorePlatform,
  proxies: {
    velocity: { lines: ["1.21"], folders: ["libertybans"], jars: libertyBansJars("libertybans"), commands: LIBERTYBANS_COMMANDS, answers: LIBERTYBANS_ANSWERS,
      unavailableOn: { latest: LIBERTYBANS_ON_VELOCITY_4, folia: LIBERTYBANS_ON_VELOCITY_4 } },
    bungeecord: { lines: ["latest", "1.21", "legacy", "folia"], folders: ["LibertyBans"], jars: libertyBansJars("LibertyBans"), commands: LIBERTYBANS_COMMANDS,
      answers: LIBERTYBANS_ANSWERS },
  },
  folders: ["LibertyBans"],
  jars: libertyBansJars("LibertyBans"),
  runningDuringImport: true,
  commands: LIBERTYBANS_COMMANDS,
  answers: LIBERTYBANS_ANSWERS,
  expects: { banReason: "Cheating", muteMillis: MUTE_HOURS * HOUR_MS, warnings: true, kicks: true, ipBans: "unattributed", pardonIssuer: null, lifted: true, history: "first-login" },
};

const BANMANAGER_ANSWERS = / has been (?:temporarily muted|warned|permanently banned|unbanned)\b.* by Console/;

const BANMANAGER_PROXY_COMMANDS: SourcePlugin["commands"] = (names) => [
  `bmtempmute ${names.muted} ${MUTE_HOURS.toString()}h Spam`,
  `bmwarn ${names.muted} Language`,
  `bmban ${names.lifted} Mistake`,
  `bmunban ${names.lifted} Appeal accepted`,
  `bmban ${names.banned} Cheating`,
  `bmbanip ${names.banned} ${IP_BAN_REASON}`,
];

export const BANMANAGER: SourcePlugin = {
  scenario: "banmanager-import",
  source: "banmanager",
  description: "the real BanManager 7.11.0: punishments made with its commands on its H2 database arrive in modl, read through its own connection",
  topologies: TOPOLOGY_NAMES,
  lines: ["latest", "1.21", "folia"],
  coverage: COVERAGE.onePerCorePlatform,
  unavailableOn: notOnFolia("BanManager 7.11.0"),
  proxies: {
    velocity: { lines: ["latest", "1.21", "folia"], folders: ["banmanager"], jars: [plainJar("banmanagerVelocity", "BanManagerVelocity-7.11.0.jar")],
      commands: BANMANAGER_PROXY_COMMANDS },
    bungeecord: { lines: ["latest", "1.21", "legacy", "folia"], folders: ["BanManager"],
      jars: [plainJar("banmanagerBungeecord", "BanManagerBungeeCord-7.11.0.jar")], commands: BANMANAGER_PROXY_COMMANDS },
  },
  folders: ["BanManager"],
  jars: [plainJar("banmanager", "BanManagerBukkit-7.11.0.jar")],
  runningDuringImport: true,
  commands: (names) => [
    `banmanager:tempmute ${names.muted} ${MUTE_HOURS}h Spam`,
    `banmanager:warn ${names.muted} Language`,
    `banmanager:ban ${names.lifted} Mistake`,
    `banmanager:unban ${names.lifted} Appeal accepted`,
    `banmanager:ban ${names.banned} Cheating`,
    `banmanager:banip ${names.banned} ${IP_BAN_REASON}`,
  ],
  answers: BANMANAGER_ANSWERS,
  expects: { banReason: "Cheating", muteMillis: MUTE_HOURS * HOUR_MS, warnings: true, kicks: false, ipBans: "unattributed", pardonIssuer: "Console", lifted: true, history: "first-login" },
};

const BANSYSTEM_MUTE_ID = 6;
const BANSYSTEM_BAN_ID = 1;
const BANSYSTEM_LIFTED_ID = 2;
const BANSYSTEM_MUTE_MILLIS = 24 * HOUR_MS;

const BANSYSTEM_JAR: PluginJar = { artifact: "bansystemArchive", zipEntry: "BanSystem-3.1.jar", target: (pluginsDir) => join(pluginsDir, "BanSystem-3.1.jar") };
const BANSYSTEM_CLASHES: readonly string[] = ["ban", "kick", "unban", "unmute", "history", "inspect"];
const BANSYSTEM_ANSWERS = /BanSystem » (?:Du hast|Der Spieler) .*(?:gebannt|gekickt)/;
const BANSYSTEM_COMMANDS: SourcePlugin["commands"] = (names, uuidOf) => [
  `ban ${names.muted} ${BANSYSTEM_MUTE_ID.toString()}`,
  `kick ${names.muted} AFK`,
  `ban ${names.lifted} ${BANSYSTEM_LIFTED_ID.toString()}`,
  `unban ${uuidOf(names.lifted)}`,
  `ban ${names.banned} ${BANSYSTEM_BAN_ID.toString()}`,
];

export const BANSYSTEM: SourcePlugin = {
  scenario: "bansystem-import",
  source: "bansystem",
  description: "the real BanSystem 3.1 (BanSystem mit IDs): ID punishments on its SQLite database arrive in modl, read from a copy while it runs (on a proxy with Floodgate, which BanSystem needs there)",
  topologies: TOPOLOGY_NAMES,
  lines: ["latest", "1.21", "folia"],
  coverage: COVERAGE.onePerCorePlatform,
  unavailableOn: notOnFolia("BanSystem 3.1"),
  proxies: {
    velocity: { lines: ["latest", "1.21", "folia"], folders: ["BanSystem", "floodgate"],
      jars: [BANSYSTEM_JAR, plainJar("floodgateVelocity", "floodgate-velocity.jar")], commands: BANSYSTEM_COMMANDS,
      answers: BANSYSTEM_ANSWERS,
      modlCommandsOff: BANSYSTEM_CLASHES },
    bungeecord: { lines: ["latest", "1.21", "legacy", "folia"], folders: ["BanSystem", "floodgate"],
      jars: [BANSYSTEM_JAR, plainJar("floodgateBungeecord", "floodgate-bungee.jar")], commands: BANSYSTEM_COMMANDS,
      answers: BANSYSTEM_ANSWERS,
      modlCommandsOff: BANSYSTEM_CLASHES },
  },
  folders: ["BanSystem"],
  jars: [BANSYSTEM_JAR],
  runningDuringImport: true,
  commands: (names, uuidOf) => [
    `bansystem:ban ${names.muted} ${BANSYSTEM_MUTE_ID}`,
    `bansystem:kick ${names.muted} AFK`,
    `bansystem:ban ${names.lifted} ${BANSYSTEM_LIFTED_ID}`,
    `bansystem:unban ${uuidOf(names.lifted)}`,
    `bansystem:ban ${names.banned} ${BANSYSTEM_BAN_ID}`,
  ],
  answers: BANSYSTEM_ANSWERS,
  expects: {
    banReason: "Unerlaubte Clientmodifikation/Hackclient",
    muteMillis: BANSYSTEM_MUTE_MILLIS,
    warnings: false,
    kicks: true,
    ipBans: "none",
    pardonIssuer: "Console",
    lifted: true,
    history: "last-login",
  },
};

const VANILLA_MEMBER = "lobby";
const ESSENTIALS_ON_FOLIA = notOnFolia("EssentialsX 2.22.0, which makes the mutes,");
const VANILLA_COMMANDS: SourcePlugin["commands"] = (names) => [
  `essentials:mute ${names.muted} ${MUTE_HOURS.toString()}h Spam`,
  `minecraft:kick ${names.muted} Saving`,
  `minecraft:ban-ip ${names.banned} ${IP_BAN_REASON}`,
  `minecraft:ban ${names.banned} Cheating`,
];

function vanillaBehindProxy(lines: readonly LineName[]): ProxyVariant {
  return {
    lines,
    unavailableOn: ESSENTIALS_ON_FOLIA,
    folders: ["Essentials"],
    jars: [plainJar("essentials", "EssentialsX-2.22.0.jar")],
    commands: VANILLA_COMMANDS,
    seededOn: VANILLA_MEMBER,
    carried: ["banned-players.json", "banned-ips.json", join("plugins", "Essentials", "userdata")],
  };
}

export const VANILLA: SourcePlugin = {
  scenario: "vanilla-import",
  source: "vanilla",
  description: "banned-players.json, banned-ips.json, and EssentialsX 2.22.0 mutes made with real commands arrive in modl (on a network: made on lobby, copied to the proxy)",
  topologies: TOPOLOGY_NAMES,
  lines: ["latest", "1.21", "legacy", "folia"],
  coverage: COVERAGE.onePerCorePlatform,
  unavailableOn: ESSENTIALS_ON_FOLIA,
  proxies: { velocity: vanillaBehindProxy(["latest", "1.21", "folia"]), bungeecord: vanillaBehindProxy(["latest", "1.21", "legacy", "folia"]) },
  folders: ["Essentials"],
  jars: [plainJar("essentials", "EssentialsX-2.22.0.jar")],
  cleanupFiles: ["banned-players.json", "banned-ips.json"],
  runningDuringImport: true,
  commands: VANILLA_COMMANDS,
  cleanupCommands: (_serverDir, names) => [`minecraft:pardon ${names.banned}`],
  settled: (serverDir, names) => {
    const user = join(serverDir, "plugins", "Essentials", "userdata", `${offlineUuid(names.muted)}.yml`);
    return existsSync(user) && readFileSync(user, "utf8").includes('muted: true');
  },
  expects: { banReason: "Cheating", muteMillis: MUTE_HOURS * HOUR_MS, warnings: false, kicks: false, ipBans: "unattributed", pardonIssuer: null, lifted: false, history: "none" },
};

const MOD_SERVER_CREATED = "2026-01-01 12:00:00 +0000";
const UNUSED_ADDRESS = "203.0.113.7";
const NOT_ON_A_MOD_PROXY = "a mod server has no BungeeCord forwarding, and on Velocity the core runs on the proxy, where the ban lists are carried from a Paper member";

function vanillaBanLists(serverDir: string, names: SeedNames): void {
  const entry = { created: MOD_SERVER_CREATED, source: "Server", expires: "forever" };
  writeFileSync(join(serverDir, "banned-players.json"),
    JSON.stringify([{ uuid: offlineUuid(names.banned), name: names.banned, ...entry, reason: "Cheating" }], null, 2));
  writeFileSync(join(serverDir, "banned-ips.json"), JSON.stringify([{ ip: UNUSED_ADDRESS, ...entry, reason: IP_BAN_REASON }], null, 2));
}

export const VANILLA_ON_MODS: SourcePlugin = {
  scenario: "vanilla-import-mods",
  source: "vanilla",
  description: "the banned-players.json and banned-ips.json of a Fabric, NeoForge, or Forge server arrive in modl (the lists are written in the server's own format: modl replaces /ban, and the mod servers have no minecraft: command names to reach the vanilla one)",
  topologies: PAPER_TOPOLOGIES,
  lines: MOD_LINE_NAMES,
  coverage: COVERAGE.onePerCorePlatform,
  proxies: { velocity: NOT_ON_A_MOD_PROXY, bungeecord: NOT_ON_A_MOD_PROXY },
  folders: [],
  jars: [],
  cleanupFiles: ["banned-players.json", "banned-ips.json"],
  runningDuringImport: true,
  commands: () => [],
  writes: vanillaBanLists,
  expects: { banReason: "Cheating", muteMillis: null, warnings: false, kicks: false, ipBans: "unowned", pardonIssuer: null, lifted: false, history: "none" },
};

export function readFromCopy(plugin: SourcePlugin, store: string): SourcePlugin {
  return {
    ...plugin,
    scenario: `${plugin.scenario.replace(/-import$/, "")}-stopped-import`,
    topologies: PAPER_TOPOLOGIES,
    description: `${plugin.description.split(":")[0] ?? plugin.source}: after the plugin is removed, modl reads a copy of its ${store} files`,
    runningDuringImport: false,
  };
}

const ADVANCEDBAN_CONFIG = "config.yml";

function withMariaDb(config: string, sidecar: MariaDbSidecar): string | null {
  const { host, port, database, username, password } = sidecar.connection;
  const replacements: [RegExp, string][] = [
    [/^UseMySQL: false$/m, "UseMySQL: true"],
    [/^ {2}IP: .*$/m, `  IP: ${host}`],
    [/^ {2}DB-Name: .*$/m, `  DB-Name: ${database}`],
    [/^ {2}Username: .*$/m, `  Username: ${username}`],
    [/^ {2}Password: .*$/m, `  Password: '${password}'`],
    [/^ {2}Port: .*$/m, `  Port: ${port.toString()}`],
  ];
  let written = config;
  for (const [pattern, line] of replacements) {
    if (!pattern.test(written)) return null;
    written = written.replace(pattern, line);
  }
  return written;
}

export const ADVANCEDBAN_MARIADB: SourcePlugin = {
  ...ADVANCEDBAN,
  scenario: "advancedban-mariadb-import",
  description: "the real AdvancedBan 2.3.0 on a MariaDB server: punishments made with its commands arrive in modl, read over the network while it runs",
  topologies: PAPER_TOPOLOGIES,
  lines: ["latest", "1.21", "folia"],
  coverage: COVERAGE.referenceLinePerBackend,
  runningDuringImport: true,
  prepare: async (t: ScenarioContext, pluginsDir: string) => {
    await MariaDbSidecar.pull();
    const sidecar = await MariaDbSidecar.start(t.env.state.project, MARIADB_DATABASE, MARIADB_USER);
    const jar = await ensureArtifact("advancedban", t.logger);
    const defaults = await readJarEntry(jar, ADVANCEDBAN_CONFIG);
    t.require(defaults, `${jar} has no ${ADVANCEDBAN_CONFIG}`);
    const config = withMariaDb(defaults, sidecar);
    t.require(config, `the ${ADVANCEDBAN_CONFIG} of ${jar} has no MySQL section to point at MariaDB`);
    const folder = join(pluginsDir, "AdvancedBan");
    mkdirSync(folder, { recursive: true });
    writeFileSync(join(folder, ADVANCEDBAN_CONFIG), config);
  },
  release: async (t: ScenarioContext) => MariaDbSidecar.stop(t.env.state.project),
};
