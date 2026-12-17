import { lineOf, lineSummary } from "../lines";
import { settings } from "../settings";
import type { TopologyName, UpOptions } from "../state";
import { memoryMegabytes } from "./compose";
import { network, networkBungee } from "./network";
import { remote } from "./remote";
import { standalone } from "./standalone";
import type { TopologyDefinition } from "./types";
import { BOT_GATEWAY_MEMORY_MB, botGatewayVersion } from "./bot-gateway";

export const TOPOLOGIES: Record<TopologyName, TopologyDefinition> = { standalone, network, "network-bungee": networkBungee, remote };

export function publishedPorts(definition: TopologyDefinition, options: Parameters<TopologyDefinition["servers"]>[0]): number[] {
  return definition
    .servers(options)
    .flatMap((spec) => [spec.ports.game, spec.ports.rcon, spec.ports.http])
    .filter((port): port is number => port !== undefined);
}

const UNCAPPED_SERVER_HEADROOM_MB = 512;

export function topologyMemoryMegabytes(options: UpOptions): number {
  const gateway = botGatewayVersion(options) === null ? 0 : BOT_GATEWAY_MEMORY_MB;
  return TOPOLOGIES[options.topology]
    .servers(options)
    .reduce((total, spec) => total + (spec.memory === null ? settings().backendHeapMb + UNCAPPED_SERVER_HEADROOM_MB : memoryMegabytes(spec.memory.limit)), gateway);
}

export function corePlatform(options: UpOptions): string {
  const definition = TOPOLOGIES[options.topology];
  const core = definition.servers(options).find((spec) => spec.name === definition.roles.core);
  if (core === undefined) throw new Error(`the ${options.topology} topology has no server named ${definition.roles.core}`);
  const line = lineSummary(lineOf(options));
  switch (core.kind) {
    case "paper":
      return `${line.server} ${line.paper}`;
    case "velocity":
      return `Velocity ${line.velocity ?? "none"}`;
    case "bungeecord":
      return `BungeeCord ${line.bungeecord}`;
    case "backend":
      throw new Error(`the ${options.topology} topology runs its core on the modl server`);
  }
}

export type DataHost = "embedded" | "server";

export function dataHost(options: UpOptions): DataHost {
  const definition = TOPOLOGIES[options.topology];
  const data = definition.servers(options).find((spec) => spec.name === definition.roles.data);
  if (data === undefined) throw new Error(`the ${options.topology} topology has no server named ${definition.roles.data}`);
  return data.kind === "backend" ? "server" : "embedded";
}
