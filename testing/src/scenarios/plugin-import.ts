import { copyFileSync, cpSync, existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { ensureArtifact } from "../lib/artifacts";
import { patchYamlFile, YamlSnapshot } from "../lib/config-files";
import { ConsoleCommands, ImportMessages, PlayerNotices } from "../lib/contract";
import { jsonArray, jsonField, jsonString } from "../lib/http";
import { walkJar } from "../lib/jar";
import { lineOf } from "../lib/lines";
import type { LineName, TopologyName, UpOptions } from "../lib/state";
import { modlDir } from "../lib/topologies/server-files";
import { errorMessage, offlineUuid, removePath } from "../lib/util";
import { defineScenario, type Scenario, type ScenarioContext } from "./framework";
import { awaitImportEnded, ensureSetupFinished, isNoteOfKind, latestImportJob, playerProfile, punishmentData, typeOrdinalOf } from "./import-support";
import { expectJoinRefused } from "./join-support";
import {
  ADVANCEDBAN,
  ADVANCEDBAN_MARIADB,
  BANMANAGER,
  BANSYSTEM,
  HOUR_MS,
  IP_BAN_REASON,
  LIBERTYBANS,
  readFromCopy,
  VANILLA,
  VANILLA_ON_MODS,
  type IpBanExpectation,
  type PluginJar,
  type ProxyPlatform,
  type SeedNames,
  type SourcePlugin,
} from "./plugin-import-sources";

const IMPORT_TIMEOUT_MS = 600_000;
const RESTART_TIMEOUT_MS = 420_000;
const SEED_TIMEOUT_MS = 240_000;
const JOIN_SETTLE_MS = 1000;
const COMMAND_QUIET_MS = 700;
const COMMAND_TIMEOUT_MS = 4000;
const SETTLE_TIMEOUT_MS = 60_000;
const SETTLE_POLL_MS = 1000;
const BAN_ORDINAL = 2;
const MUTE_ORDINAL = 1;
const KICK_ORDINAL = 0;
const PARDON = "PARDON";
const VANILLA_BAN_LISTS = ["banned-players.json", "banned-ips.json"] as const;
const PROXY_OF: Partial<Record<TopologyName, ProxyPlatform>> = { network: "velocity", "network-bungee": "bungeecord" };

const UNATTRIBUTED_IP_BANS: Readonly<Record<Extract<IpBanExpectation, "unattributed" | "unowned">, string>> = {
  unattributed: "the IP ban of an address every bot shared went to no account",
  unowned: "an IP ban of an address no account used went to no account",
};

async function placeJar(t: ScenarioContext, jar: PluginJar, pluginsDir: string): Promise<void> {
  const artifact = await ensureArtifact(jar.artifact, t.logger);
  const target = jar.target(pluginsDir);
  mkdirSync(dirname(target), { recursive: true });
  const entry = jar.zipEntry;
  if (entry === undefined) {
    copyFileSync(artifact, target);
    return;
  }
  let found = false;
  await walkJar(artifact, {
    wants: (name) => name === entry,
    visit: async (_, read) => {
      writeFileSync(target, await read());
      found = true;
    },
  });
  t.require(found, `${artifact} has no ${entry}`);
}

function removePlugin(plugin: SourcePlugin, serverDir: string, keepFolders: boolean): void {
  const pluginsDir = join(serverDir, "plugins");
  for (const jar of plugin.jars) {
    const target = jar.target(pluginsDir);
    if (dirname(target) === pluginsDir) removePath(target);
  }
  if (keepFolders) return;
  const folders = new Set(plugin.folders.map((folder) => folder.toLowerCase()));
  const present = existsSync(pluginsDir) ? readdirSync(pluginsDir) : [];
  for (const entry of present) {
    if (folders.has(entry.toLowerCase())) removePath(join(pluginsDir, entry));
  }
  for (const file of plugin.cleanupFiles ?? []) removePath(join(serverDir, file));
}

function onTopology(plugin: SourcePlugin, topology: TopologyName): SourcePlugin {
  const platform = PROXY_OF[topology];
  if (platform === undefined) return plugin;
  const variant = plugin.proxies[platform];
  if (typeof variant === "string") throw new Error(`${plugin.scenario} does not run on ${topology}: ${variant}`);
  const placed: SourcePlugin = { ...plugin, lines: variant.lines, folders: variant.folders, jars: variant.jars, commands: variant.commands,
    modlCommandsOff: variant.modlCommandsOff ?? [] };
  if (variant.seededOn !== undefined) placed.seededOn = variant.seededOn;
  if (variant.carried !== undefined) placed.carried = variant.carried;
  return placed;
}

function linesOf(plugin: SourcePlugin): LineName[] {
  const lines = new Set<LineName>(plugin.lines);
  for (const topology of plugin.topologies) {
    const platform = PROXY_OF[topology];
    const variant = platform === undefined ? undefined : plugin.proxies[platform];
    if (variant !== undefined && typeof variant !== "string") for (const line of variant.lines) lines.add(line);
  }
  return [...lines];
}

function unsupportedOn(plugin: SourcePlugin, options: UpOptions): string | null {
  const platform = PROXY_OF[options.topology];
  if (platform === undefined) {
    const unavailable = plugin.unavailableOn?.[options.line];
    if (unavailable !== undefined) return unavailable;
    return plugin.lines.includes(options.line) ? null : `not applicable on the ${options.line} line (runs on ${plugin.lines.join(", ")})`;
  }
  const variant = plugin.proxies[platform];
  if (typeof variant === "string") return variant;
  const unavailable = variant.unavailableOn?.[options.line];
  if (unavailable !== undefined) return unavailable;
  return variant.lines.includes(options.line)
    ? null
    : `not applicable on the ${options.line} line behind ${platform} (runs on ${variant.lines.join(", ")})`;
}

class ModlCommands {
  private readonly file: string;
  private saved: YamlSnapshot | null = null;

  constructor(serverDir: string) {
    this.file = join(modlDir(serverDir), "config.yml");
  }

  get changed(): boolean {
    return this.saved !== null;
  }

  turnOff(names: readonly string[]): void {
    if (names.length === 0) return;
    const keys = names.map((name) => `commands.${name}`);
    this.saved = new YamlSnapshot(this.file, keys);
    patchYamlFile(this.file, Object.fromEntries(keys.map((key) => [key, ""])));
  }

  restore(): void {
    this.saved?.restore();
    this.saved = null;
  }
}

function punishmentsOf(profile: unknown): unknown[] {
  return jsonArray(profile, "punishments");
}

function durationOf(punishment: unknown): number {
  const raw = jsonField(punishmentData(punishment), "duration");
  return typeof raw === "number" ? raw : Number(raw ?? 0);
}

function isActive(punishment: unknown): boolean {
  return jsonField(punishmentData(punishment), "active") === true;
}

function reasonOf(punishment: unknown): string | null {
  return jsonString(punishmentData(punishment), "reason");
}

function modificationsOf(punishment: unknown): unknown[] {
  return jsonArray(punishment, "modifications");
}

async function verifyImport(t: ScenarioContext, plugin: SourcePlugin, names: SeedNames): Promise<void> {
  const banned = await playerProfile(t, offlineUuid(names.banned));
  const muted = await playerProfile(t, offlineUuid(names.muted));
  const lifted = await playerProfile(t, offlineUuid(names.lifted));
  t.evidence("banned", banned);
  t.evidence("muted", muted);
  t.evidence("lifted", lifted);

  const bans = punishmentsOf(banned).filter((punishment) => typeOrdinalOf(punishment) === BAN_ORDINAL);
  t.check("the ban arrived active and issued by the console", bans.some((ban) => isActive(ban)
    && jsonString(ban, "issuerName") === "Console" && reasonOf(ban) === plugin.expects.banReason), bans);

  const muteMillis = plugin.expects.muteMillis;
  if (muteMillis !== null) {
    const mutes = punishmentsOf(muted).filter((punishment) => typeOrdinalOf(punishment) === MUTE_ORDINAL);
    t.check("the temporary mute arrived active with its duration", mutes.some((mute) => isActive(mute)
      && Math.abs(durationOf(mute) - muteMillis) <= HOUR_MS), mutes);
  }

  if (plugin.expects.warnings) {
    const notes = jsonArray(muted, "notes");
    t.check("the warning became a warning note", notes.some((note) => isNoteOfKind(note, "WARNING")
      && jsonString(note, "text") === "Language"), notes);
  }
  if (plugin.expects.kicks) {
    t.check("the kick arrived as a kick", punishmentsOf(muted).some((punishment) => typeOrdinalOf(punishment) === KICK_ORDINAL
      && reasonOf(punishment) === "AFK"), punishmentsOf(muted));
  }
  if (plugin.expects.lifted) {
    const liftedBans = punishmentsOf(lifted).filter((punishment) => typeOrdinalOf(punishment) === BAN_ORDINAL);
    const pardoned = liftedBans.filter((ban) => !isActive(ban)
      && modificationsOf(ban).some((modification) => (jsonString(modification, "type") ?? "").includes(PARDON)));
    t.check("the lifted ban arrived pardoned", pardoned.length === 1, liftedBans);
    const issuer = plugin.expects.pardonIssuer;
    if (issuer !== null) {
      t.check("the pardon names who lifted it", pardoned.some((ban) => modificationsOf(ban).some((modification) =>
        jsonString(modification, "type") === "MANUAL_PARDON" && jsonString(modification, "issuerName") === issuer)), pardoned);
    }
  }
  const everyPunishment = [...punishmentsOf(banned), ...punishmentsOf(muted), ...punishmentsOf(lifted)];
  switch (plugin.expects.ipBans) {
    case "alt-blocking":
      t.check("the IP ban arrived as an alt-blocking ban", everyPunishment.some((punishment) => typeOrdinalOf(punishment) === BAN_ORDINAL
        && jsonField(punishmentData(punishment), "altBlocking") === true && isActive(punishment)), everyPunishment);
      break;
    case "unattributed":
    case "unowned":
      t.check(UNATTRIBUTED_IP_BANS[plugin.expects.ipBans], everyPunishment.every((punishment) => reasonOf(punishment) !== IP_BAN_REASON), everyPunishment);
      break;
    case "none":
      break;
  }
  if (plugin.expects.history) {
    t.check("the address history arrived", jsonArray(banned, "ipAddresses").length > 0, jsonArray(banned, "ipAddresses"));
  }
  t.check("the player names arrived", jsonArray(muted, "usernames").some((entry) => jsonString(entry, "username") === names.muted),
    jsonArray(muted, "usernames"));
}

interface Placement {
  core: string;
  coreDir: string;
  holder: string;
  holderDir: string;
}

function placementOf(t: ScenarioContext, plugin: SourcePlugin): Placement {
  const core = t.coreServer;
  const holder = plugin.seededOn ?? core;
  return { core, coreDir: t.env.server(core).dataDir, holder, holderDir: t.env.server(holder).dataDir };
}

interface ImportRun {
  readonly plugin: SourcePlugin;
  readonly placement: Placement;
  readonly names: SeedNames;
  readonly modlCommands: ModlCommands;
  pluginMayRun: boolean;
}

async function restartPlacement(t: ScenarioContext, placement: Placement): Promise<void> {
  if (placement.holder !== placement.core) await t.restart(placement.holder);
  await t.restart(placement.core);
}

async function seed(t: ScenarioContext, { plugin, placement, names }: ImportRun): Promise<void> {
  for (const name of [names.banned, names.muted, names.lifted]) await t.bot(name);
  await t.sleep(JOIN_SETTLE_MS);
  const about = new RegExp([names.banned, names.muted, names.lifted].flatMap((name) => [name, offlineUuid(name)]).join("|"), "i");
  for (const command of plugin.commands(names, offlineUuid)) {
    await t.consoleRun(command, { server: placement.holder, about, settleMs: COMMAND_QUIET_MS, timeoutMs: COMMAND_TIMEOUT_MS });
  }
  await t.sleep(COMMAND_QUIET_MS);
  plugin.writes?.(placement.holderDir, names);
  t.quitAllBots();
  const settled = plugin.settled;
  if (settled === undefined) return;
  const deadline = Date.now() + SETTLE_TIMEOUT_MS;
  while (!settled(placement.holderDir, names)) {
    t.require(Date.now() < deadline, `${plugin.source} did not write its data within ${SETTLE_TIMEOUT_MS.toString()}ms`);
    await t.sleep(SETTLE_POLL_MS);
  }
}

function carryToCore(plugin: SourcePlugin, placement: Placement): void {
  for (const path of plugin.carried ?? []) {
    const from = join(placement.holderDir, path);
    if (!existsSync(from)) continue;
    const to = join(placement.coreDir, path);
    removePath(to);
    mkdirSync(dirname(to), { recursive: true });
    cpSync(from, to, { recursive: true });
  }
}

function removeCarried(plugin: SourcePlugin, placement: Placement): void {
  if (plugin.carried === undefined) return;
  for (const path of plugin.carried) removePath(join(placement.coreDir, path));
  removePlugin({ ...plugin, jars: [], cleanupFiles: [] }, placement.coreDir, false);
}

function bannedAddresses(serverDir: string): string[] {
  const file = join(serverDir, "banned-ips.json");
  if (!existsSync(file)) return [];
  const parsed: unknown = JSON.parse(readFileSync(file, "utf8"));
  return Array.isArray(parsed) ? parsed.map((entry) => jsonString(entry, "ip")).filter((ip): ip is string => ip !== null) : [];
}

async function liftServerBans(t: ScenarioContext, { plugin, placement, names }: ImportRun): Promise<void> {
  if (!(await t.env.isRunning(placement.holder))) {
    for (const file of VANILLA_BAN_LISTS) removePath(join(placement.holderDir, file));
    return;
  }
  const { paper } = lineOf(t.env.state.options);
  try {
    const commands = [...(plugin.cleanupCommands?.(placement.holderDir, names) ?? []),
      ...bannedAddresses(placement.holderDir).map((ip) => paper.vanillaCommand(`pardon-ip ${ip}`))];
    for (const command of commands) await t.consoleRun(command, { server: placement.holder });
  } catch (error) {
    t.note(`the bans on ${placement.holder} could not be lifted over its console: ${errorMessage(error)}`);
  }
}

async function clearLeftovers(t: ScenarioContext, run: ImportRun): Promise<void> {
  await liftServerBans(t, run);
  removePlugin(run.plugin, run.placement.holderDir, false);
  removeCarried(run.plugin, run.placement);
}

async function leavePluginBehind(t: ScenarioContext, run: ImportRun): Promise<void> {
  await clearLeftovers(t, run);
  run.modlCommands.restore();
  await restartPlacement(t, run.placement);
  run.pluginMayRun = false;
}

function previewNumber(lines: readonly string[], pattern: RegExp): number | null {
  const match = lines.map((line) => pattern.exec(line)).find((found) => found !== null);
  return match?.[1] === undefined ? null : Number(match[1]);
}

async function runImport(t: ScenarioContext, plugin: SourcePlugin): Promise<void> {
  const detected = await t.consoleExpect(ConsoleCommands.importSources, ImportMessages.detected, { timeoutMs: 60_000 });
  t.check(`${plugin.source} is detected`, (detected.matched ?? "").includes(plugin.source), detected.matched);
  const preview = await t.consoleExpect(ConsoleCommands.importSourcePreview(plugin.source), ImportMessages.previewReady,
    { timeoutMs: 120_000 });
  const counts = preview.lines.map((line) => ImportMessages.previewCounts.exec(line)).find((match) => match !== null);
  t.evidence("preview", preview.lines);
  const seededMutes = plugin.expects.muteMillis === null ? 0 : 1;
  t.check("the preview counted the seeded punishments", counts !== undefined && Number(counts[1]) >= 2 && Number(counts[2]) >= seededMutes,
    counts ?? null);
  if (plugin.expects.ipBans === "unowned") {
    const scoped = previewNumber(preview.lines, ImportMessages.previewScoped);
    const withoutAccount = previewNumber(preview.lines, ImportMessages.previewWithoutAccount);
    t.check("the preview read the IP ban as IP-wide", scoped !== null && scoped >= 1, preview.lines);
    t.check("the preview left the IP ban without an account out", withoutAccount !== null && withoutAccount >= 1, preview.lines);
  }
  await t.consoleExpect(ConsoleCommands.importSourceConfirm(plugin.source, "widen keep"), ImportMessages.started, { timeoutMs: 120_000 });
  const id = jsonString(await latestImportJob(t), "id");
  t.require(id, "the started import has no id");
  const job = await awaitImportEnded(t, id, IMPORT_TIMEOUT_MS);
  t.evidence("job", job);
  t.check("the import completed", jsonString(job, "status") === "completed", job);
  t.check("the job names its source", jsonString(job, "type") === plugin.source, job);
  t.check("no player failed", Number(jsonField(job, "exportFailed") ?? 0) === 0, job);
}

async function installPlugin(t: ScenarioContext, run: ImportRun): Promise<void> {
  const { plugin, placement, modlCommands } = run;
  await clearLeftovers(t, run);
  const pluginsDir = join(placement.holderDir, "plugins");
  for (const jar of plugin.jars) await placeJar(t, jar, pluginsDir);
  await plugin.prepare?.(t, pluginsDir);
  modlCommands.turnOff(plugin.modlCommandsOff ?? []);
  run.pluginMayRun = true;
  await restartPlacement(t, placement);
}

function pluginImportScenario(source: SourcePlugin): Scenario {
  return defineScenario({
    name: source.scenario,
    description: source.description,
    topologies: source.topologies,
    lines: linesOf(source),
    coverage: source.coverage,
    unsupportedBy: (options) => unsupportedOn(source, options),
    async run(t: ScenarioContext) {
      const plugin = onTopology(source, t.env.state.topology);
      const placement = placementOf(t, plugin);
      const run: ImportRun = {
        plugin,
        placement,
        names: { banned: t.playerName("Ban"), muted: t.playerName("Mute"), lifted: t.playerName("Lift") },
        modlCommands: new ModlCommands(placement.coreDir),
        pluginMayRun: false,
      };
      let finished = false;

      await t.step("the modl setup is finished", async () => ensureSetupFinished(t), { timeoutMs: 120_000 });

      try {
        await t.step("the real plugin is installed", async () => installPlugin(t, run), {
          timeoutMs: 2 * RESTART_TIMEOUT_MS + 300_000,
          allowConsoleErrors: true,
        });
        await importAndVerify(t, run);
        finished = true;
      } finally {
        try {
          if (!finished) {
            await t.step("the plugin and its data are removed again", async () => {
              if (run.pluginMayRun || run.modlCommands.changed) await leavePluginBehind(t, run);
              else await clearLeftovers(t, run);
            }, { timeoutMs: 2 * RESTART_TIMEOUT_MS, allowConsoleErrors: true });
          }
        } finally {
          await plugin.release?.(t);
        }
      }
    },
  });
}

async function importAndVerify(t: ScenarioContext, run: ImportRun): Promise<void> {
  const { plugin, placement, names } = run;
  await t.step("punishments are made with the plugin's own console commands", async () => seed(t, run), {
    timeoutMs: SEED_TIMEOUT_MS,
    allowConsoleErrors: true,
  });

  if (!plugin.runningDuringImport) {
    await t.step(
      "the plugin is removed and its data stays",
      async () => {
        removePlugin(plugin, placement.holderDir, true);
        await t.restart(placement.holder);
        run.pluginMayRun = false;
      },
      { timeoutMs: RESTART_TIMEOUT_MS, allowConsoleErrors: true },
    );
  }

  if (plugin.carried !== undefined) {
    await t.step(`the data is copied to the ${placement.core} like the documentation says`, () => {
      carryToCore(plugin, placement);
    });
  }

  await t.step("modl imports the data", async () => runImport(t, plugin), {
    timeoutMs: IMPORT_TIMEOUT_MS + 300_000,
    allowConsoleErrors: plugin.runningDuringImport,
  });

  await t.step("the imported punishments are right", async () => verifyImport(t, plugin, names), { timeoutMs: 120_000 });

  await t.step(
    "without the plugin, modl itself refuses the banned player",
    async () => {
      await leavePluginBehind(t, run);
      await expectJoinRefused(t, names.banned, PlayerNotices.banned);
    },
    { timeoutMs: 2 * RESTART_TIMEOUT_MS + 120_000, allowConsoleErrors: true },
  );
}

export const advancedbanImport = pluginImportScenario(ADVANCEDBAN);
export const advancedbanMariaDbImport = pluginImportScenario(ADVANCEDBAN_MARIADB);
export const bansystemStoppedImport = pluginImportScenario(readFromCopy(BANSYSTEM, "SQLite"));
export const libertybansStoppedImport = pluginImportScenario(readFromCopy(LIBERTYBANS, "HSQLDB"));
export const banmanagerStoppedImport = pluginImportScenario(readFromCopy(BANMANAGER, "H2"));
export const libertybansImport = pluginImportScenario(LIBERTYBANS);
export const banmanagerImport = pluginImportScenario(BANMANAGER);
export const bansystemImport = pluginImportScenario(BANSYSTEM);
export const vanillaImport = pluginImportScenario(VANILLA);
export const vanillaImportOnMods = pluginImportScenario(VANILLA_ON_MODS);
