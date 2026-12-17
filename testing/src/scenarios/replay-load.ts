import type { TestBot } from "../lib/bots/bot";
import { execInContainer } from "../lib/docker";
import { RECORD_EVERY_PLAYER } from "../lib/contract";
import { lineOf } from "../lib/lines";
import { SETUP_REPLAY_CHOICE } from "../lib/setup-choices";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { captureReplayOf } from "./support";

const BOTS = 30;
const LOAD_ROUNDS = 14;
const ROUND_MS = 5000;
const SPREAD_BLOCKS = 600;
const MSPT_BUDGET_SHARE_OF_TICK = 0.05;
const SURFACE_Y = -59;
const RSS_BUDGET_MEGABYTES = 64 * 1.1 + 48;
const TICK_MS = 50;
const SETTLE_MS = 10_000;

interface RoundTicks {
  busyMs: number | null;
  tps: number | null;
  raw: string;
}

type Rcon = (command: string) => Promise<string>;

interface TickSource {
  readRound(rcon: Rcon): Promise<RoundTicks>;
}

const paperTicks: TickSource = {
  async readRound(rcon: Rcon): Promise<RoundTicks> {
    const mspt = await rcon("mspt");
    const tps = await rcon("tps");
    return { busyMs: lastFiveSecondsAverage(mspt), tps: firstNumber(tps), raw: mspt };
  },
};

const foliaTicks: TickSource = {
  async readRound(rcon: Rcon): Promise<RoundTicks> {
    const report = await rcon("tps");
    const utilisation = reportValue(report, /Utilisation:\s*([\d.]+)%/);
    return {
      busyMs: utilisation === null ? null : (utilisation / 100) * TICK_MS,
      tps: reportValue(report, /Lowest Region TPS:\s*([\d.]+)/),
      raw: report,
    };
  },
};

function reportValue(report: string, pattern: RegExp): number | null {
  const match = pattern.exec(report.replace(/§./g, ""));
  return match?.[1] === undefined ? null : Number(match[1]);
}

function tickSource(t: ScenarioContext): TickSource {
  return lineOf(t.env.state.options).paper.regionized ? foliaTicks : paperTicks;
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
  medianTps: number | null;
  rssMegabytes: number | null;
  lastReport: string;
}

export const replayLoad = defineScenario({
  name: "replay-load",
  description: "30 players travel across terrain generated beforehand, once with replays off and once with every player auto-recorded; the median tick time of the 5-second rounds rises by at most 5 percent of a tick",
  topologies: ["standalone", "remote"],
  coverage: COVERAGE.oneTopology,
  lines: ["latest", "1.21", "folia"],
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

async function measureLoad(t: ScenarioContext, server: string, names: readonly string[]): Promise<void> {
  await t.step("the terrain both passes visit is generated first", async () => {
    await configureReplays(t, server, false);
    await travel(t, server, names, async () => Promise.resolve());
    t.quitAllBots();
  }, { timeoutMs: 600_000 });
  const off = await t.step("load with replays off", async () => {
    await configureReplays(t, server, false);
    return runLoad(t, server, names, "replays off");
  }, { timeoutMs: 600_000 });
  const on = await t.step("load with every player auto-recorded", async () => {
    await configureReplays(t, server, true);
    return runLoad(t, server, names, "auto-record on", true);
  }, { timeoutMs: 600_000 });

  await t.step("recording stays within the MSPT budget", () => {
    t.evidence("load samples", [off, on]);
    const before = off.medianBusyMs;
    const after = on.medianBusyMs;
    t.require(before !== null && after !== null, `tick times could not be read (${off.lastReport} / ${on.lastReport})`);
    const budget = before + TICK_MS * MSPT_BUDGET_SHARE_OF_TICK;
    t.check(`median round MSPT with recording (${after.toFixed(2)} ms) is within the budget (${budget.toFixed(2)} ms, off ${before.toFixed(2)} ms)`, after <= budget, { off, on });
    t.check("the server keeps 20 TPS while recording", (on.medianTps ?? 0) >= 19.5, on.medianTps);
    const rssDelta = (on.rssMegabytes ?? 0) - (off.rssMegabytes ?? 0);
    t.check(`resident memory grows by at most the replay budget (${String(rssDelta)} MB)`, rssDelta <= RSS_BUDGET_MEGABYTES, { off: off.rssMegabytes, on: on.rssMegabytes });
  });
}

async function configureReplays(t: ScenarioContext, server: string, enabled: boolean): Promise<void> {
  t.quitAllBots();
  await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, enabled });
  await t.restart(server);
}

async function travel(t: ScenarioContext, server: string, names: readonly string[], afterRound: (rcon: Rcon) => Promise<void>): Promise<void> {
  const bots: TestBot[] = [];
  for (const name of names) bots.push(await t.bot(name));
  const rcon = async (command: string): Promise<string> => t.env.console(server).rcon(command);
  await t.sleep(SETTLE_MS);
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
    await t.sleep(ROUND_MS);
    await afterRound(rcon);
  }
}

async function runLoad(t: ScenarioContext, server: string, names: readonly string[], label: string, capture = false): Promise<LoadSample> {
  const ticks = tickSource(t);
  const rounds: RoundTicks[] = [];
  await travel(t, server, names, async (rcon) => {
    rounds.push(await ticks.readRound(rcon));
  });
  const rssMegabytes = await javaRss(t, server);
  const first = names[0];
  if (capture && first !== undefined) {
    const captured = await captureReplayOf(t, first);
    t.evidence("replay captured under load", { bytes: captured.file.length, sections: captured.replay.sections.size, events: captured.replay.events.length });
  }
  t.quitAllBots();
  const roundBusyMs = rounds.flatMap((round) => round.busyMs === null ? [] : [round.busyMs]);
  const tps = rounds.flatMap((round) => round.tps === null ? [] : [round.tps]);
  const sample: LoadSample = {
    label,
    roundBusyMs,
    medianBusyMs: roundBusyMs.length === LOAD_ROUNDS ? median(roundBusyMs) : null,
    medianTps: median(tps),
    rssMegabytes,
    lastReport: rounds.at(-1)?.raw ?? "",
  };
  t.evidence(label, sample);
  return sample;
}

function numbers(text: string): number[] {
  return [...text.replace(/§./g, "").matchAll(/\d+(?:\.\d+)?/g)].map((match) => Number(match[0]));
}

function lastFiveSecondsAverage(text: string): number | null {
  return numbers(text.split(/\r?\n/).slice(1).join(" "))[0] ?? null;
}

function firstNumber(text: string): number | null {
  const values = numbers(text.replace(/^[^:]*:/, ""));
  return values[0] ?? null;
}

async function javaRss(t: ScenarioContext, server: string): Promise<number | null> {
  const script = "for p in /proc/[0-9]*; do if tr '\\0' ' ' < $p/cmdline 2>/dev/null | grep -q java; then grep VmRSS $p/status; fi; done";
  const result = await execInContainer(t.env.server(server).container, ["/bin/sh", "-c", script]);
  const kilobytes = numbers(result.stdout)[0];
  return kilobytes === undefined ? null : Math.round(kilobytes / 1024);
}
