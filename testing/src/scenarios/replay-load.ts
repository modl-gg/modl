import type { TestBot } from "../lib/bots/bot";
import { ConnectedPlatforms, RECORD_EVERY_PLAYER } from "../lib/contract";
import { botDaemonStatus } from "../lib/bots/daemon-client";
import { runningProjectContainers } from "../lib/docker";
import { contendedFromOutside, cpuLoadBetween, readCpuCounters, type CpuCounters, type CpuLoad, type ScenarioProcesses } from "../lib/host-cpu";
import { liveHeapMegabytes } from "../lib/jvm-heap";
import { lineOf } from "../lib/lines";
import type { GameServerBuild } from "../lib/paper";
import type { UpOptions } from "../lib/state";
import { SETUP_REPLAY_CHOICE } from "../lib/setup-choices";
import type { VoiceClient } from "../lib/voice/client";
import { versionAtLeast } from "../lib/voice/hosts";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { captureReplayOf } from "./support";
import { setVoiceEvidence } from "./voice-evidence-support";

const BOTS = 30;
const LOAD_ROUNDS = 14;
const ROUND_MS = 5000;
const SPREAD_BLOCKS = 600;
const MSPT_BUDGET_SHARE_OF_TICK = 0.05;
const SURFACE_Y = -59;
const LIVE_HEAP_SLACK_MEGABYTES = 48;
const LIVE_HEAP_BUDGET_MEGABYTES = RECORD_EVERY_PLAYER.memoryBudgetMb * 1.1 + LIVE_HEAP_SLACK_MEGABYTES;
const TICK_MS = 50;
const SETTLE_MS = 10_000;
const CONTENDED_ROUNDS_SHARE = 0.25;
const VOICE_BOTS = 20;
const VOICE_FRAMES_PER_ROUND = 200;

interface RoundTicks {
  busyMs: number | null;
  raw: string;
}

type Rcon = (command: string) => Promise<string>;

interface TickSource {
  readRound(rcon: Rcon): Promise<RoundTicks>;
}

const paperTicks: TickSource = {
  async readRound(rcon: Rcon): Promise<RoundTicks> {
    const mspt = await rcon("mspt");
    return { busyMs: lastFiveSecondsAverage(mspt), raw: mspt };
  },
};

const foliaTicks: TickSource = {
  async readRound(rcon: Rcon): Promise<RoundTicks> {
    const report = await rcon("tps");
    const utilisation = reportValue(report, /Utilisation:\s*([\d.]+)%/);
    return { busyMs: utilisation === null ? null : (utilisation / 100) * TICK_MS, raw: report };
  },
};

function reportValue(report: string, pattern: RegExp): number | null {
  const match = pattern.exec(report.replace(/§./g, ""));
  return match?.[1] === undefined ? null : Number(match[1]);
}

const PAPER_MSPT_SINCE = "1.15.2";

function tickSourceOf(build: GameServerBuild): TickSource | null {
  if (build.regionized) return foliaTicks;
  return build.connectedPlatform === ConnectedPlatforms.spigot && versionAtLeast(build.minecraftVersion, PAPER_MSPT_SINCE) ? paperTicks : null;
}

function withoutTickReport(options: UpOptions): string | null {
  const build = lineOf(options).paper;
  return tickSourceOf(build) === null ? `${build.software} ${build.minecraftVersion} reports no tick time over RCON (Paper's mspt or Folia's tps)` : null;
}

function tickSource(t: ScenarioContext): TickSource {
  const source = tickSourceOf(lineOf(t.env.state.options).paper);
  if (source === null) throw new Error(withoutTickReport(t.env.state.options) ?? "no tick report");
  return source;
}

function median(values: readonly number[]): number | null {
  const sorted = [...values].sort((a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  const upper = sorted[middle];
  if (upper === undefined) return null;
  const lower = sorted.length % 2 === 0 ? sorted[middle - 1] : upper;
  return lower === undefined ? null : (lower + upper) / 2;
}

interface LoadSample {
  label: string;
  roundBusyMs: number[];
  medianBusyMs: number | null;
  roundCpu: CpuLoad[];
  contendedRounds: number;
  liveHeapMegabytes: number;
  lastReport: string;
}

function contended(sample: LoadSample): boolean {
  return sample.contendedRounds >= Math.ceil(LOAD_ROUNDS * CONTENDED_ROUNDS_SHARE);
}

export const replayLoad = defineScenario({
  name: "replay-load",
  description: "30 players travel across terrain generated beforehand, once with replays off and once with every player auto-recorded; the median tick time of the 5-second rounds rises by at most 5 percent of a tick",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.oneTopology,
  lines: ["latest", "1.21", "folia"],
  exclusive: true,
  async run(t: ScenarioContext) {
    const server = t.coreServer;
    const names = Array.from({ length: BOTS }, (_, index) => t.playerName(`L${String(index)}`));

    try {
      await measureLoad(t, server, names);
    } finally {
      await t.step("replays are off again as the setup wizard left them", async () => {
        await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, ...SETUP_REPLAY_CHOICE });
      });
    }
  },
});

interface LoadExtras {
  capture?: boolean;
  voice?: boolean;
}

interface TravelHooks {
  afterRound(rcon: Rcon): Promise<void>;
  beforeRounds?(): Promise<void>;
  duringRound?(): Promise<void>;
}

function judgeLoad(t: ScenarioContext, off: LoadSample, on: LoadSample, heapBudgetMegabytes: number | null, what: string): void {
  t.evidence("load samples", [off, on]);
  const before = off.medianBusyMs;
  const after = on.medianBusyMs;
  t.require(before !== null && after !== null, `tick times could not be read (${off.lastReport} / ${on.lastReport})`);
  if (heapBudgetMegabytes !== null) {
    const heapDelta = on.liveHeapMegabytes - off.liveHeapMegabytes;
    t.check(`the live heap after a full GC grows by at most the budget plus ${String(LIVE_HEAP_SLACK_MEGABYTES)} MB (${String(heapDelta)} MB)`,
      heapDelta <= heapBudgetMegabytes, { off: off.liveHeapMegabytes, on: on.liveHeapMegabytes });
  }
  const budget = before + TICK_MS * MSPT_BUDGET_SHARE_OF_TICK;
  const withinBudget = after <= budget && after < TICK_MS;
  if (!withinBudget && (contended(off) || contended(on))) {
    t.inconclusive(`the median round MSPT with ${what} (${after.toFixed(2)} ms, budget ${budget.toFixed(2)} ms, off ${before.toFixed(2)} ms) was measured `
      + `while processes outside this scenario kept at least half the host CPUs busy (${String(off.contendedRounds)} off and ${String(on.contendedRounds)} on rounds of ${String(LOAD_ROUNDS)})`);
    return;
  }
  t.check(`median round MSPT with ${what} (${after.toFixed(2)} ms) is within the budget (${budget.toFixed(2)} ms, off ${before.toFixed(2)} ms)`, after <= budget, { off, on });
  t.check(`the median round keeps 20 TPS with ${what} (under 50 ms per tick)`, after < TICK_MS, after);
}

export const voiceLoad = defineScenario({
  name: "voice-load",
  description: "20 players talk in voice chat while they travel, once with voice evidence off and once with every player buffered; the median tick time of the 5-second rounds rises by at most 5 percent of a tick",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  unsupportedBy: withoutTickReport,
  exclusive: true,
  async run(t: ScenarioContext) {
    const server = t.coreServer;
    const names = Array.from({ length: VOICE_BOTS }, (_, index) => t.playerName(`V${String(index)}`));
    try {
      await t.step("the terrain both passes visit is generated first", async () => {
        await setVoiceEvidence(t, false);
        await travel(t, server, names, { afterRound: async () => Promise.resolve() });
        t.quitAllBots();
      }, { timeoutMs: 600_000 });
      const off = await t.step("load with voice evidence off", async () => {
        await setVoiceEvidence(t, false);
        return runLoad(t, server, names, "voice evidence off", { voice: true });
      }, { timeoutMs: 600_000 });
      const on = await t.step("load with every player buffered", async () => {
        await setVoiceEvidence(t, true);
        return runLoad(t, server, names, "every player buffered", { voice: true });
      }, { timeoutMs: 600_000 });
      await t.step("buffering stays within the MSPT budget", () => {
        judgeLoad(t, off, on, null, "every player buffered");
      });
    } finally {
      await t.step("voice evidence is off again", async () => setVoiceEvidence(t, false));
    }
  },
});

async function measureLoad(t: ScenarioContext, server: string, names: readonly string[]): Promise<void> {
  await t.step("the terrain both passes visit is generated first", async () => {
    await configureReplays(t, server, false);
    await travel(t, server, names, { afterRound: async () => Promise.resolve() });
    t.quitAllBots();
  }, { timeoutMs: 600_000 });
  const off = await t.step("load with replays off", async () => {
    await configureReplays(t, server, false);
    return runLoad(t, server, names, "replays off");
  }, { timeoutMs: 600_000 });
  const on = await t.step("load with every player auto-recorded", async () => {
    await configureReplays(t, server, true);
    return runLoad(t, server, names, "auto-record on", { capture: true });
  }, { timeoutMs: 600_000 });

  await t.step("recording stays within the MSPT budget", () => {
    judgeLoad(t, off, on, LIVE_HEAP_BUDGET_MEGABYTES, "recording");
  });
}

async function configureReplays(t: ScenarioContext, server: string, enabled: boolean): Promise<void> {
  t.quitAllBots();
  await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, enabled });
  await t.restart(server);
}

async function travel(t: ScenarioContext, server: string, names: readonly string[], hooks: TravelHooks, voices?: VoiceClient[]): Promise<void> {
  const bots: TestBot[] = [];
  for (const name of names) bots.push(await t.bot(name));
  if (voices !== undefined) for (const bot of bots) voices.push(await t.voice(bot));
  const rcon = async (command: string): Promise<string> => t.env.console(server).rcon(command);
  await t.sleep(SETTLE_MS);
  await hooks.beforeRounds?.();
  for (let round = 0; round < LOAD_ROUNDS; round++) {
    const gather = round % 3 === 2;
    await Promise.all(bots.map(async (bot, index) => {
      const angle = (index / bots.length) * Math.PI * 2 + round;
      const distance = gather ? 4 : SPREAD_BLOCKS * (0.3 + 0.7 * ((round * 7 + index) % 10) / 10);
      const x = Math.round(Math.cos(angle) * distance);
      const z = Math.round(Math.sin(angle) * distance);
      await rcon(`tp ${bot.username} ${String(x)} ${String(SURFACE_Y)} ${String(z)}`);
    }));
    if (gather) await Promise.all(bots.slice(0, 10).map(async (bot) => bot.wander(2000)));
    await Promise.all([t.sleep(ROUND_MS), hooks.duringRound?.()]);
    await hooks.afterRound(rcon);
  }
}

async function runLoad(t: ScenarioContext, server: string, names: readonly string[], label: string, extras: LoadExtras = {}): Promise<LoadSample> {
  const ticks = tickSource(t);
  const container = t.env.server(server).container;
  const rounds: RoundTicks[] = [];
  const roundCpu: CpuLoad[] = [];
  let processes: ScenarioProcesses | null = null;
  let lastCounters: CpuCounters | null = null;
  const voices: VoiceClient[] = [];
  await travel(t, server, names, {
    async afterRound(rcon) {
      rounds.push(await ticks.readRound(rcon));
      if (processes === null) return;
      const counters = await readCpuCounters(processes);
      if (lastCounters !== null) roundCpu.push(cpuLoadBetween(lastCounters, counters));
      lastCounters = counters;
    },
    async beforeRounds() {
      processes = await scenarioProcesses(t, container);
      lastCounters = await readCpuCounters(processes);
    },
    async duringRound() {
      await Promise.all(voices.map(async (voice) => voice.speak("pink-noise", VOICE_FRAMES_PER_ROUND)));
    },
  }, extras.voice === true ? voices : undefined);
  const first = names[0];
  if (extras.capture === true && first !== undefined) {
    const captured = await captureReplayOf(t, first);
    t.evidence("replay captured under load", { bytes: captured.file.length, sections: captured.replay.sections.size, events: captured.replay.events.length });
  }
  const live = await liveHeapMegabytes(container);
  t.quitAllBots();
  const roundBusyMs = rounds.flatMap((round) => round.busyMs === null ? [] : [round.busyMs]);
  const sample: LoadSample = {
    label,
    roundBusyMs,
    medianBusyMs: roundBusyMs.length === LOAD_ROUNDS ? median(roundBusyMs) : null,
    roundCpu,
    contendedRounds: roundCpu.filter(contendedFromOutside).length,
    liveHeapMegabytes: live,
    lastReport: rounds.at(-1)?.raw ?? "",
  };
  t.evidence(label, sample);
  return sample;
}

async function scenarioProcesses(t: ScenarioContext, core: string): Promise<ScenarioProcesses> {
  const [containers, daemon] = await Promise.all([runningProjectContainers(t.env.state.project), botDaemonStatus()]);
  return { core, others: containers.filter((name) => name !== core), botPid: daemon.pid ?? null };
}

function numbers(text: string): number[] {
  return [...text.replace(/§./g, "").matchAll(/\d+(?:\.\d+)?/g)].map((match) => Number(match[0]));
}

function lastFiveSecondsAverage(text: string): number | null {
  return numbers(text.split(/\r?\n/).slice(1).join(" "))[0] ?? null;
}
