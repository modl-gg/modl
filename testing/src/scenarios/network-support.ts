import { ConsoleCommands, Endpoints } from "../lib/contract/contract";
import { runDocker } from "../lib/docker/docker";
import { HttpStatus, jsonArray, jsonField, jsonString } from "../lib/panel/http";
import { listProxiedServers, type ListedProxiedServer, type ProxiedServerState } from "../lib/panel/server-keys";
import { escapeRegExp, sleep } from "../lib/util";
import type { ScenarioContext } from "./framework/framework";

const CONNECT_TIMEOUT_SECONDS = 5;

export async function canConnect(container: string, host: string, port: number): Promise<boolean> {
  const probe = `exec 3<>/dev/tcp/${host}/${String(port)}`;
  const result = await runDocker(["exec", container, "timeout", String(CONNECT_TIMEOUT_SECONDS), "bash", "-c", probe], {
    allowFailure: true,
    timeoutMs: 30_000,
  });
  return result.code === 0;
}

export async function proxyLocation(t: ScenarioContext, player: string): Promise<string | null> {
  const listed = new RegExp(`\\[[\\w-]+\\] \\(\\d+\\): (?:.*,\\s*)?${escapeRegExp(player)}(?:,|\\s*$)`);
  const result = await t.env.console("proxy").run(ConsoleCommands.velocityPlayerList, { expect: listed, timeoutMs: 6000 });
  for (const line of result.lines) {
    const match = /\[([\w-]+)\] \(\d+\): (.*)$/.exec(line);
    if (match?.[2]?.split(/,\s*/).includes(player)) return match[1] ?? null;
  }
  return null;
}

export interface HubMember {
  name: string;
  keyName: string | null;
  hubConnected: boolean;
}

function isMember(server: unknown): boolean {
  return jsonString(server, "role") === "SERVER_ROLE_MEMBER";
}

export function isLinkedMember(server: unknown): boolean {
  return isMember(server) && jsonField(server, "hubConnected") === true;
}

export async function hubMembers(t: ScenarioContext): Promise<HubMember[]> {
  const result = await t.instance.apiWithCredentials(Endpoints.connectedServers);
  t.require(result.status === HttpStatus.ok, `the connected servers list answered ${result.status}: ${result.text}`);
  return jsonArray(result.json, "servers")
    .filter(isMember)
    .map((server) => ({
      name: jsonString(server, "name") ?? "",
      keyName: jsonString(server, "keyName"),
      hubConnected: isLinkedMember(server),
    }));
}

export async function awaitMembersOnHub(t: ScenarioContext, members: readonly string[], timeoutMs = 90_000): Promise<HubMember[]> {
  const deadline = Date.now() + timeoutMs;
  let linked: HubMember[] = [];
  while (Date.now() < deadline) {
    linked = (await hubMembers(t)).filter((member) => member.hubConnected);
    if (members.every((name) => linked.some((member) => member.name === name || member.keyName === name))) return linked;
    await sleep(1000);
  }
  return t.fail(`servers ${members.join(", ")} are not all linked to the network hub (linked: ${linked.map((member) => member.name).join(", ") || "none"})`);
}

export async function awaitProxiedServer(t: ScenarioContext, name: string, state: ProxiedServerState, timeoutMs = 60_000): Promise<ListedProxiedServer> {
  const deadline = Date.now() + timeoutMs;
  let listed: ListedProxiedServer[] = [];
  while (Date.now() < deadline) {
    listed = await listProxiedServers(t.instance);
    const match = listed.find((server) => server.name === name && server.state === state);
    if (match) return match;
    await sleep(1000);
  }
  t.evidence("proxy servers", listed);
  return t.fail(`the panel does not list the proxy server ${name} as ${state}`);
}

export function memberNames(t: ScenarioContext): string[] {
  return t.env.serverNames().filter((name) => t.env.server(name).role === "member");
}
