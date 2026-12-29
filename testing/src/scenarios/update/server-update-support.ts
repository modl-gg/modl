import { z } from "zod";
import { patchYamlFile } from "../../lib/server/config-files";
import { ConsolePatterns, ServerUpdateMessages, ServerUpdateStatuses } from "../../lib/contract/contract";
import { apiErrorCode, HttpStatus } from "../../lib/panel/http";
import type { LogMark } from "../../lib/console/logs";
import { releaseVersion, type ReleaseName } from "../../lib/release-fixtures";
import { installedModlJars, isModServer, modlConfigFile } from "../../lib/topology/server-files";
import { sha256OfFile } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";
import { awaitConsole, awaitStatus, currentVersion, installedModlFile, releasedModlFile } from "./update-support";

const INSTALL_SWITCH = "update_checker.install";

const SERVER_REPORT = z.object({
  status: z.string(),
  version: z.string(),
  problem: z.string().optional(),
});

const SERVER_UPDATE = z.object({
  name: z.string().default(""),
  pluginVersion: z.string().default(""),
  connected: z.boolean().default(false),
  update: SERVER_REPORT.nullish(),
});

const SERVER_UPDATES = z.object({
  servers: z.array(SERVER_UPDATE).default([]),
  rollout: z.object({ version: z.string(), phase: z.string(), panelReady: z.boolean().default(false) }).nullish(),
});

export type ServerUpdates = z.infer<typeof SERVER_UPDATES>;
export type ServerUpdate = z.infer<typeof SERVER_UPDATE>;
export type ServerReport = z.infer<typeof SERVER_REPORT>;

export function serverUpdates(status: unknown): ServerUpdates {
  return SERVER_UPDATES.parse(status);
}

function serverNamed(updates: ServerUpdates, name: string): ServerUpdate | undefined {
  return updates.servers.find((server) => server.name === name);
}

export function minecraftServers(t: ScenarioContext): string[] {
  const names = t.env.serverNames().filter((name) => t.env.server(name).role !== "backend");
  return [t.coreServer, ...names.filter((name) => name !== t.coreServer)];
}

export function panelHostFirst(t: ScenarioContext): string[] {
  return [...new Set([t.env.state.dataServer, ...minecraftServers(t)])];
}

export function hasOwnPanelServer(t: ScenarioContext): boolean {
  return t.env.server(t.env.state.dataServer).role === "backend";
}

export function swapsWhileStopping(t: ScenarioContext, server: string): boolean {
  const { role, dataDir } = t.env.server(server);
  return role === "proxy" || isModServer(dataDir);
}

export async function awaitServers(
  t: ScenarioContext,
  description: string,
  accept: (updates: ServerUpdates, status: unknown) => boolean,
): Promise<ServerUpdates> {
  return serverUpdates(await awaitStatus(t, description, (status) => accept(serverUpdates(status), status)));
}

export async function awaitReports(
  t: ScenarioContext,
  servers: readonly string[],
  expected: ServerReport,
): Promise<ServerUpdates> {
  return awaitServers(t, `${expected.status} for modl ${expected.version} on ${servers.join(", ")}`, (updates) =>
    servers.every((name) => {
      const server = serverNamed(updates, name);
      const report = server?.update ?? null;
      return server?.connected === true
        && report !== null
        && report.status === expected.status
        && report.version === expected.version
        && (expected.problem === undefined || report.problem === expected.problem);
    }));
}

export async function awaitRestartRequest(t: ScenarioContext, servers: readonly string[], name: ReleaseName, since: ReadonlyMap<string, LogMark>): Promise<void> {
  await awaitReports(t, servers, { status: ServerUpdateStatuses.restart, version: releaseVersion(name) });
  for (const server of servers) await awaitConsole(t, server, ServerUpdateMessages.ready, markOf(since, server));
}

export async function awaitEveryServerOn(t: ScenarioContext, name: ReleaseName): Promise<void> {
  const version = releaseVersion(name);
  const servers = minecraftServers(t);
  await awaitServers(t, `modl ${version} on every server and no update in progress`, (updates, status) =>
    currentVersion(status) === version
      && (updates.rollout ?? null) === null
      && servers.every((server) => {
        const listed = serverNamed(updates, server);
        return listed?.connected === true
          && listed.pluginVersion === version
          && (listed.update?.status ?? ServerUpdateStatuses.current) === ServerUpdateStatuses.current;
      }));
}

export async function awaitPluginVersion(t: ScenarioContext, server: string, name: ReleaseName): Promise<void> {
  const version = releaseVersion(name);
  await awaitServers(t, `${server} reporting modl ${version}`, (updates) => serverNamed(updates, server)?.pluginVersion === version);
}

export async function markServers(t: ScenarioContext): Promise<ReadonlyMap<string, LogMark>> {
  return new Map(await Promise.all(minecraftServers(t).map(async (name) => [name, await t.env.log(name).mark()] as const)));
}

export function markOf(marks: ReadonlyMap<string, LogMark>, server: string): LogMark {
  const mark = marks.get(server);
  if (mark === undefined) throw new Error(`the console of ${server} was not marked`);
  return mark;
}

export async function restartInto(t: ScenarioContext, server: string, name: ReleaseName, readiness: "ready" | "answering"): Promise<LogMark> {
  t.quitAllBots();
  t.evidence(`${server} stopped`, await t.env.stopGracefully(server));
  const since = await t.env.log(server).mark();
  await t.env.startExisting(server);
  if (readiness === "ready") await t.env.waitReady(server, since);
  else await t.env.waitForMinecraft(server, since, "none");
  await expectModlFile(t, server, name);
  return since;
}

export async function restartWithInstalls(t: ScenarioContext, server: string, installs: boolean): Promise<LogMark> {
  t.quitAllBots();
  await t.env.stopGracefully(server);
  patchYamlFile(modlConfigFile(t.env.server(server).dataDir), { [INSTALL_SWITCH]: installs });
  const since = await t.env.log(server).mark();
  await t.env.startExisting(server);
  await t.env.waitForMinecraft(server, since, "none");
  return since;
}

export async function expectModlFile(t: ScenarioContext, server: string, name: ReleaseName): Promise<void> {
  const installed = installedModlFile(t, server);
  const found = await installedModlJars(t.env.server(server).dataDir);
  t.require(found.length === 1 && found[0] === installed, `${server} must hold only ${installed}, found ${found.join(", ") || "no modl file"}`);
  const [actual, released] = await Promise.all([sha256OfFile(installed), sha256OfFile(releasedModlFile(t, server, name))]);
  t.check(`the modl file of ${server} is modl ${releaseVersion(name)}`, actual === released, { file: installed, actual, released });
}

export async function expectNoLine(t: ScenarioContext, server: string, pattern: RegExp, since: LogMark): Promise<void> {
  const lines = await t.env.log(server).find(pattern, since);
  t.check(`${server} did not print ${pattern.source}`, lines.length === 0, lines.map((line) => line.text));
}

export async function changeRollout(t: ScenarioContext, endpoint: string): Promise<ServerUpdates> {
  const result = await t.instance.api(endpoint, { method: "POST" });
  t.require(result.status === HttpStatus.ok || result.status === HttpStatus.accepted, `POST ${endpoint} returned ${result.status} ${apiErrorCode(result) ?? ""}`);
  return serverUpdates(result.json);
}

export async function awaitCoreStarted(t: ScenarioContext, since: LogMark): Promise<void> {
  await awaitConsole(t, t.coreServer, ConsolePatterns.pluginBooted, since);
}
