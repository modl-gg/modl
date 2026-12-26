import { botDaemonStatus } from "../lib/bots/daemon-client";
import { runningProjectContainers } from "../lib/docker";
import type { ScenarioProcesses } from "../lib/host-cpu";
import type { ScenarioContext } from "./framework";

export async function scenarioProcesses(t: ScenarioContext, server: string): Promise<ScenarioProcesses> {
  const core = t.env.server(server).container;
  const [containers, daemon] = await Promise.all([runningProjectContainers(t.env.state.project), botDaemonStatus()]);
  return { core, others: containers.filter((name) => name !== core), botPid: daemon.pid ?? null };
}
