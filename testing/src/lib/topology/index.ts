import { lineOf, lineSummary } from "../server/lines";
import { tcpPorts, type HostPort } from "../docker/ports";
import type { TopologyName, UpOptions } from "../environment/state";
import { budgetedContainers } from "./cpu-budget";
import { network, networkBungee } from "./network";
import { remote } from "./remote";
import { standalone } from "./standalone";
import type { PortPlan, TopologyDefinition } from "./types";
import { voiceHostPorts } from "./voice-relay";

export const TOPOLOGIES: Record<TopologyName, TopologyDefinition> = { standalone, network, "network-bungee": networkBungee, remote };

export function serverHostPorts(ports: PortPlan): HostPort[] {
  return [...tcpPorts([ports.game, ports.rcon, ports.http]), ...voiceHostPorts(ports.voice)];
}

export function publishedPorts(definition: TopologyDefinition, options: Parameters<TopologyDefinition["servers"]>[0]): HostPort[] {
  return definition.servers(options).flatMap((spec) => serverHostPorts(spec.ports));
}

export function topologyMemoryMegabytes(options: UpOptions): number {
  return budgetedContainers(TOPOLOGIES[options.topology].servers(options), options).reduce((total, container) => total + container.memoryMb, 0);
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
