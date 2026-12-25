import { AiStub } from "../lib/ai-stub";
import type { TestBot } from "../lib/bots/bot";
import { Endpoints, REPORT_TICKET_ID } from "../lib/contract";
import { oftenContended } from "../lib/host-cpu";
import { contendedBefore, HostLoadWatch, type TimedLoad } from "../lib/host-load-watch";
import { apiErrorCode, HttpStatus, jsonArray, jsonField, jsonString } from "../lib/http";
import {
  AutomodDecisions,
  LiveChatModes,
  LiveEndpoints,
  LiveErrors,
  LiveLadderStates,
  LiveOutcomeModes,
  LivePlayerTexts,
  LiveRuleActions,
  LiveStaffTexts,
} from "../lib/live-contract";
import { TOPOLOGY_NAMES } from "../lib/state";
import { achievedPerSecond, steadyPace, type Pace } from "../lib/steady-pace";
import { errorMessage, offlineUuid, sleep } from "../lib/util";
import { COVERAGE, defineScenario, StepFailure, type ScenarioContext } from "./framework";
import {
  automodTicket,
  awaitEpisodes,
  CHAT_ABUSE,
  connectStub,
  EPISODE_TIMEOUT_MS,
  episodesOf,
  findAutomodTicket,
  LIVE_MODEL,
  liveSettings,
  offerChatAbuse,
  putPolicy,
  readOriginal,
  restore,
  ROOMY_ESCALATION,
  setChatMode,
  setPolicy,
  stopStub,
  termList,
} from "./live-moderation-support";
import { expectOk, linkedOwnerBot, scenarioProcesses, send } from "./support";

const BLOCK_WORD = "harnessblockterm";
const WARN_WORD = "harnesswarnterm";
const FLAG_WORD = "harnessflagterm";
const REGEX_SAMPLE = "harness417code";
const RULES_PICKUP_MS = 45_000;
const DELIVERY_MS = 3000;
const DELIVERY_POLL_MS = 100;
const LOG_UPLOAD_MS = 20_000;
const RAID_TIMEOUT_MS = 60_000;
const POLL_MS = 1000;
const CASE_TIMEOUT_MS = 240_000;
const RAID_LINE = `join the ${FLAG_WORD} raid server right now everyone`;
const RAIDERS = 5;
const SEED_PLAYERS = 17;
const SEED_ROUNDS = 3;
const LOAD_PLAYERS = 40;
const LOAD_PACE: Pace = { perSecond: 20, durationMs: 600_000, maxCatchUpMs: 2000 };
const LOAD_MIN_PER_SECOND = 19;
const LOAD_FLAG_EVERY = 50;
const LOAD_REPORT_AT_MS = 300_000;
const TICKET_MESSAGE_MS = 20_000;
const ANALYSIS_TIMEOUT_MS = 30_000;
const QUEUE_TIMEOUT_MS = 60_000;
const LOGS_PER_PLAYER = 500;
const MISSING_LINES_NAMED = 5;
const CHAT_CAPTURE_MS = 1500;
const REPORTER_MESSAGES_KEPT = 20;
const NO_RAID = {
  flaggedSharePercent: 100,
  flaggedFloorPlayers: 1000,
  flaggedWindowSeconds: 10,
  repeatMinCharacters: 256,
  repeatPlayers: 100,
  repeatWindowSeconds: 5,
};
const HOST_CONTENDED = "while processes outside this scenario kept at least half the CPUs busy";
const FLAG_RULES = { termLists: [termList("harness-flag", LiveRuleActions.flag, FLAG_WORD)], allowTerms: [], regexRules: [] };

function flagRulesWith(...extra: readonly ReturnType<typeof termList>[]): typeof FLAG_RULES {
  return { ...FLAG_RULES, termLists: [...FLAG_RULES.termLists, ...extra] };
}

const HARNESS_RULES = {
  termLists: [termList("harness-block", LiveRuleActions.block, BLOCK_WORD), termList("harness-warn", LiveRuleActions.warn, WARN_WORD)],
  allowTerms: [],
  regexRules: [{ id: "harness-regex", pattern: "harness[0-9]{3}code", action: LiveRuleActions.block }],
};

function marker(prefix: string): string {
  return `${prefix}${Date.now().toString(36)}`;
}

function hasReceived(observer: TestBot, since: number, text: string): boolean {
  return observer.messagesSince(since).some((message) => message.text.includes(text));
}

async function received(t: ScenarioContext, observer: TestBot, since: number, text: string): Promise<boolean> {
  const deadline = Date.now() + DELIVERY_MS;
  while (!hasReceived(observer, since, text) && Date.now() < deadline) await t.sleep(DELIVERY_POLL_MS);
  return hasReceived(observer, since, text);
}

async function awaitRulesLoaded(t: ScenarioContext, speaker: TestBot): Promise<void> {
  const deadline = Date.now() + RULES_PICKUP_MS;
  while (Date.now() < deadline) {
    const since = speaker.lastSeq;
    speaker.chat(`${BLOCK_WORD} ${marker("probe")}`);
    if (await speaker.awaitMessage(LivePlayerTexts.blocked, 4000, since).then(() => true, () => false)) return;
  }
  t.fail(`${speaker.username} was never told a message breaks the chat rules within ${RULES_PICKUP_MS / 1000} seconds`);
}

async function blockedMessage(t: ScenarioContext, speaker: TestBot, observer: TestBot, line: string): Promise<{ delivered: boolean; told: boolean }> {
  const speakerSince = speaker.lastSeq;
  const observerSince = observer.lastSeq;
  speaker.chat(line);
  const told = await speaker.awaitMessage(LivePlayerTexts.blocked, 8000, speakerSince).then(() => true, () => false);
  const delivered = await received(t, observer, observerSince, line);
  return { delivered, told };
}

async function chatLogs(t: ScenarioContext, player: string): Promise<unknown[]> {
  const result = await t.instance.apiWithCredentials(LiveEndpoints.chatLogs(offlineUuid(player), LOGS_PER_PLAYER), { auth: "api-key" });
  t.require(result.status === HttpStatus.ok, `reading the chat logs of ${player} returned ${result.status}`);
  return jsonArray(result.json, "entries");
}

async function awaitLoggedLine(t: ScenarioContext, player: string, text: string): Promise<unknown> {
  const deadline = Date.now() + LOG_UPLOAD_MS;
  while (Date.now() < deadline) {
    const entry = (await chatLogs(t, player)).find((candidate) => jsonString(candidate, "message") === text);
    if (entry !== undefined) return entry;
    await sleep(POLL_MS);
  }
  return t.fail(`the chat log of ${player} never contained "${text}"`);
}

async function awaitEveryLineLogged(t: ScenarioContext, player: string, sent: readonly string[]): Promise<void> {
  const deadline = Date.now() + LOG_UPLOAD_MS;
  let missing = sent;
  while (Date.now() < deadline) {
    const logged = new Set((await chatLogs(t, player)).map((entry) => jsonString(entry, "message")));
    missing = sent.filter((line) => !logged.has(line));
    if (missing.length === 0) return;
    await sleep(POLL_MS);
  }
  t.fail(`the chat log of ${player} lacks ${String(missing.length)} of ${String(sent.length)} lines, first ${missing.slice(0, MISSING_LINES_NAMED).join(", ")}`);
}

async function checkRuleTest(t: ScenarioContext): Promise<void> {
  await t.step("the rule test runs the saved rules without chatting", async () => {
    const blocked = await expectOk(t, "POST", LiveEndpoints.test, { text: `you ${BLOCK_WORD.toUpperCase()} there` });
    t.evidence("test", blocked.json);
    t.check("a block term matches in any case", jsonString(blocked.json, "action") === LiveRuleActions.block, blocked.json);
    t.check("the hit names the term list", jsonArray(blocked.json, "hits").some((hit) => jsonString(hit, "ruleId") === "harness-block"), blocked.json);
    const regex = await expectOk(t, "POST", LiveEndpoints.test, { text: `code ${REGEX_SAMPLE}` });
    t.check("a pattern matches", jsonString(regex.json, "action") === LiveRuleActions.block, regex.json);
    const clean = await expectOk(t, "POST", LiveEndpoints.test, { text: "hello there" });
    t.check("a clean line has no hits", jsonArray(clean.json, "hits").length === 0, clean.json);
    const invalid = await send(t, "POST", LiveEndpoints.test, {
      text: "anything",
      rules: { regexRules: [{ id: "broken", pattern: "(unclosed", action: LiveRuleActions.block }] },
    });
    t.check("an invalid pattern is refused", invalid.status === HttpStatus.badRequest && apiErrorCode(invalid) === LiveErrors.ruleInvalid, invalid.json);
  });
}

export const liveChatRules = defineScenario({
  name: "live-chat-rules",
  description: "panel chat rules reach the core: blocked and warned chat, a blocked private message, a pattern rule, and blocked lines in the chat log",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
    try {
      await t.step("rules are saved and live moderation measures chat", async () => {
        await setPolicy(t, { rules: HARNESS_RULES });
        await setChatMode(t, LiveChatModes.measure);
      });
      await checkRuleTest(t);
      const speaker = await t.step("the speaker joins", async () => t.bot(t.playerName("Live")));
      const observer = await t.step("an observer joins", async () => t.bot(t.playerName("Obs")));

      await t.step("the core loads the rules", async () => awaitRulesLoaded(t, speaker), { timeoutMs: RULES_PICKUP_MS + 30_000 });

      await t.step("a blocked term never reaches other players and the sender is told", async () => {
        const line = `${BLOCK_WORD} ${marker("blocked")}`;
        const outcome = await blockedMessage(t, speaker, observer, line);
        t.check("the observer does not receive the line", !outcome.delivered);
        t.check("the speaker is told the message was not sent", outcome.told);
        const entry = await awaitLoggedLine(t, speaker.username, line);
        t.evidence("logged line", entry);
        t.check("the blocked line is logged as blocked", jsonField(entry, "blocked") === true, entry);
        t.check("the log names the rule", jsonArray(entry, "ruleHits").includes("term:harness-block"), entry);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("a pattern rule blocks too", async () => {
        const outcome = await blockedMessage(t, speaker, observer, `${REGEX_SAMPLE} ${marker("regex")}`);
        t.check("the observer does not receive the line", !outcome.delivered);
        t.check("the speaker is told the message was not sent", outcome.told);
      });

      await t.step("a warned term is delivered with a warning to the sender", async () => {
        const line = `${WARN_WORD} ${marker("warned")}`;
        const speakerSince = speaker.lastSeq;
        const observerSince = observer.lastSeq;
        speaker.chat(line);
        const warned = await speaker.awaitMessage(LivePlayerTexts.warned, 8000, speakerSince).then(() => true, () => false);
        t.check("the speaker is warned", warned);
        t.check("the observer receives the line", await received(t, observer, observerSince, line));
      });

      await t.step("clean chat is untouched", async () => {
        const line = marker("clean");
        const speakerSince = speaker.lastSeq;
        const observerSince = observer.lastSeq;
        speaker.chat(line);
        await t.sleep(DELIVERY_MS);
        t.check("the observer receives the line", hasReceived(observer, observerSince, line));
        t.check("the speaker gets no rule message",
          !speaker.messagesSince(speakerSince).some((message) => LivePlayerTexts.blocked.test(message.text) || LivePlayerTexts.warned.test(message.text)));
      });

      await t.step("a private message with a blocked term is not sent", async () => {
        const text = `${BLOCK_WORD} ${marker("pm")}`;
        const speakerSince = speaker.lastSeq;
        const observerSince = observer.lastSeq;
        speaker.chat(`/tell ${observer.username} ${text}`);
        const told = await speaker.awaitMessage(LivePlayerTexts.blocked, 8000, speakerSince).then(() => true, () => false);
        t.evidence("speaker messages", speaker.messagesSince(speakerSince).map((message) => message.text));
        t.check("the speaker is told the message was not sent", told);
        t.check("the observer does not receive it", !(await received(t, observer, observerSince, text)));
      });

      await t.step("a clean private message is delivered", async () => {
        const text = marker("pmclean");
        const speakerSince = speaker.lastSeq;
        const observerSince = observer.lastSeq;
        speaker.chat(`/tell ${observer.username} ${text}`);
        const delivered = await received(t, observer, observerSince, text);
        t.evidence("messages after the private message", {
          speaker: speaker.messagesSince(speakerSince).map((message) => message.text),
          observer: observer.messagesSince(observerSince).map((message) => message.text),
        });
        t.check("the observer receives it", delivered);
      });
    } finally {
      t.quitAllBots();
      await t.step("the live moderation settings are restored", async () => restore(t, original), { allowConsoleErrors: true });
    }
  },
});

async function configureEscalation(t: ScenarioContext, stub: AiStub, policy: object = {}): Promise<void> {
  await connectStub(t, stub);
  await setPolicy(t, {
    rules: FLAG_RULES,
    escalation: ROOMY_ESCALATION,
    outcomes: { rules: [{ outcomeTarget: CHAT_ABUSE, mode: LiveOutcomeModes.flag }], alerts: [], automodTicketsPerDay: 1000, automodWebhook: false },
    ...policy,
  });
  await setChatMode(t, LiveChatModes.observe);
}

async function decideAll(t: ScenarioContext, ticketId: string): Promise<number> {
  let decided = 0;
  for (const episode of await episodesOf(t, ticketId)) {
    const id = jsonString(episode, "id");
    if (id === null || jsonString(episode, "decision") !== AutomodDecisions.pending) continue;
    await expectOk(t, "POST", LiveEndpoints.decide(ticketId, id, "apply"));
    decided += 1;
  }
  return decided;
}

async function flaggedEpisode(t: ScenarioContext, prefix: string): Promise<unknown> {
  const bot = await t.bot(t.playerName(prefix));
  bot.chat(`you are all ${FLAG_WORD} players ${marker("act")}`);
  const ticketId = await automodTicket(t, bot.username);
  const episode = (await awaitEpisodes(t, ticketId, 1))[0];
  t.require(episode !== undefined, `the automod ticket of ${bot.username} has no episode`);
  return episode;
}

async function outcomeStats(t: ScenarioContext, target: string): Promise<unknown> {
  const stats = (await expectOk(t, "GET", LiveEndpoints.stats)).json;
  return jsonArray(stats, "outcomes").find((outcome) => jsonString(outcome, "outcomeTarget") === target);
}

export const liveChatEscalation = defineScenario({
  name: "live-chat-escalation",
  description: "a flagged chat line is escalated to the live model of a stub AI provider and lands as an episode on an automod ticket; applying it punishes and counts toward readiness, and Act stays refused below the bar",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    const uncountedYet = termList("harness-run", LiveRuleActions.flag, marker("run"));
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
    try {
      const stub = await t.step("the AI stub starts", async () => AiStub.start(t.env.state.project), { timeoutMs: CASE_TIMEOUT_MS });
      await t.step("escalation is configured and live moderation observes chat", async () =>
        configureEscalation(t, stub, { raid: NO_RAID, rules: flagRulesWith(uncountedYet) }));
      const target = await t.step("the target joins", async () => t.bot(t.playerName("Esc")));

      const ticketId = await t.step("a flagged line opens an automod ticket", async () => {
        const before = (await stub.requests()).length;
        target.chat(`you are all ${FLAG_WORD} players`);
        const id = await automodTicket(t, target.username);
        const sent = (await stub.requests()).slice(before);
        t.check("the live model was asked", sent.some((request) => request.model === LIVE_MODEL), sent);
        return id;
      }, { timeoutMs: EPISODE_TIMEOUT_MS + 30_000 });

      const episodeId = await t.step("the episode carries the evidence and waits for staff", async () => {
        const episodes = await episodesOf(t, ticketId);
        t.evidence("episodes", episodes);
        const episode = episodes[0];
        t.require(episode !== undefined, "the automod ticket has no episode");
        t.check("one episode", episodes.length === 1, episodes);
        t.check("it suggests Chat Abuse", jsonString(episode, "outcomeTarget") === CHAT_ABUSE, episode);
        t.check("it is pending", jsonString(episode, "decision") === AutomodDecisions.pending, episode);
        t.check("Observe never punishes", jsonString(episode, "punishmentId") === null, episode);
        t.check("the flagged line is in the evidence", JSON.stringify(jsonField(episode, "evidence")).includes(FLAG_WORD), episode);
        const id = jsonString(episode, "id");
        t.require(id !== null, "the episode has no id");
        return id;
      });

      await t.step("applying the episode punishes and counts as agreed", async () => {
        await expectOk(t, "POST", LiveEndpoints.decide(ticketId, episodeId, "apply"));
        const episode = (await episodesOf(t, ticketId)).find((candidate) => jsonString(candidate, "id") === episodeId);
        t.check("the episode is agreed", jsonString(episode, "decision") === AutomodDecisions.agreed, episode);
        t.check("it names the punishment", jsonString(episode, "punishmentId") !== null, episode);
        const again = await send(t, "POST", LiveEndpoints.decide(ticketId, episodeId, "dismiss"));
        t.check("a second decision is refused", again.status === HttpStatus.conflict, again.json);
        const stats = await outcomeStats(t, CHAT_ABUSE);
        t.evidence("stats", stats);
        t.check("one decided episode is counted", Number(jsonField(stats, "decided") ?? 0) >= 1, stats);
        t.check("the outcome is not ready to act", jsonField(stats, "ready") !== true, stats);
      });

      await t.step("Act is refused below the readiness bar", async () => {
        const data = jsonField(await liveSettings(t), "data");
        const outcomes = jsonField(data, "outcomes");
        const refused = await putPolicy(t, {
          outcomes: { ...(typeof outcomes === "object" && outcomes !== null ? outcomes : {}), rules: [{ outcomeTarget: CHAT_ABUSE, mode: LiveOutcomeModes.act, maxMinutes: 10 }] },
        });
        t.check("the save is refused", refused.status === HttpStatus.conflict && apiErrorCode(refused) === LiveErrors.outcomeNotReady, refused.json);
      });

      await t.step("agreed episodes lift the outcome over the readiness bar", async () => {
        const seeders: TestBot[] = [];
        for (let index = 0; index < SEED_PLAYERS; index += 1) seeders.push(await t.bot(t.playerName(`Seed${String(index)}`)));
        const tickets = new Map<string, string>();
        for (let round = 0; round < SEED_ROUNDS; round += 1) {
          for (const seeder of seeders) seeder.chat(`${FLAG_WORD} round ${String(round)} ${marker("seed")}`);
          for (const seeder of seeders) {
            const seeded = tickets.get(seeder.username) ?? await automodTicket(t, seeder.username);
            tickets.set(seeder.username, seeded);
            await awaitEpisodes(t, seeded, round + 1);
          }
        }
        let decided = 0;
        for (const seeded of tickets.values()) decided += await decideAll(t, seeded);
        t.check(`every seeded episode was applied (${String(decided)})`, decided === SEED_PLAYERS * SEED_ROUNDS);
        const stats = await outcomeStats(t, CHAT_ABUSE);
        t.evidence("stats", stats);
        t.check("the outcome is ready to act", jsonField(stats, "ready") === true, stats);
      }, { timeoutMs: SEED_ROUNDS * (EPISODE_TIMEOUT_MS + 60_000) });

      await t.step("Act mutes on the next flagged line", async () => {
        await setPolicy(t, {
          outcomes: { rules: [{ outcomeTarget: CHAT_ABUSE, mode: LiveOutcomeModes.act, maxMinutes: 10 }], alerts: [], automodTicketsPerDay: 1000, automodWebhook: false },
        });
        await setChatMode(t, LiveChatModes.act);
        const episode = await flaggedEpisode(t, "Act");
        t.evidence("episode", episode);
        t.check("the episode carries the automated mute", jsonString(episode, "punishmentId") !== null, episode);
      }, { timeoutMs: EPISODE_TIMEOUT_MS + 60_000 });

      await t.step("a calibration change stops Act until it is measured again", async () => {
        await setPolicy(t, {
          rules: flagRulesWith(uncountedYet, termList("harness-extra", LiveRuleActions.flag, "harnessextraterm")),
        });
        const stats = await outcomeStats(t, CHAT_ABUSE);
        t.check("the outcome is no longer ready", jsonField(stats, "ready") !== true, stats);
        const episode = await flaggedEpisode(t, "Cal");
        t.evidence("episode", episode);
        t.check("the episode waits for staff", jsonString(episode, "punishmentId") === null, episode);
      }, { timeoutMs: EPISODE_TIMEOUT_MS + 60_000 });
    } finally {
      t.quitAllBots();
      await stopStub(t, original);
    }
  },
});

export const liveRaid = defineScenario({
  name: "live-raid",
  description: "five players repeating one flagged line raise a single raid alert for staff and a single escalation, and Measure raises none",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
    try {
      const stub = await t.step("the AI stub starts", async () => AiStub.start(t.env.state.project), { timeoutMs: CASE_TIMEOUT_MS });
      await t.step("escalation is configured", async () => configureEscalation(t, stub));
      const staff = await t.step("a linked staff member joins", async () => linkedOwnerBot(t));
      const raiders = await t.step("the raiders join", async () => {
        const bots: TestBot[] = [];
        for (let index = 0; index < RAIDERS; index += 1) bots.push(await t.bot(t.playerName(`Raid${String(index)}`)));
        return bots;
      });

      await t.step("in Measure the same line from every raider raises no alert", async () => {
        await setChatMode(t, LiveChatModes.measure);
        const since = staff.lastSeq;
        for (const raider of raiders) raider.chat(RAID_LINE);
        await t.sleep(15_000);
        t.check("no raid alert", !staff.messagesSince(since).some((message) => LiveStaffTexts.raid.test(message.text)));
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("in Observe the same line raises one raid alert and one escalation", async () => {
        await setChatMode(t, LiveChatModes.observe);
        await t.sleep(5000);
        const before = (await stub.requests()).length;
        const since = staff.lastSeq;
        for (const raider of raiders) raider.chat(`${RAID_LINE} again`);
        const alert = await staff.awaitMessage(LiveStaffTexts.raid, RAID_TIMEOUT_MS, since).then(() => true, () => false);
        t.check("staff see the raid alert", alert);
        for (const raider of raiders) raider.chat(`${RAID_LINE} again`);
        const opened = await Promise.all(raiders.map(async (raider) => findAutomodTicket(t, raider.username, 45_000)));
        const alerts = staff.messagesSince(since).filter((message) => LiveStaffTexts.raid.test(message.text));
        t.check("the alert is sent once while the raid lasts", alerts.length === 1, alerts.map((message) => message.text));
        const escalations = (await stub.requests()).slice(before).filter((request) => request.model === LIVE_MODEL);
        t.check("the raid is escalated once", escalations.length === 1, escalations);
        t.check("one automod ticket stands for the raid", opened.filter((id) => id !== null).length === 1, opened);
      }, { timeoutMs: CASE_TIMEOUT_MS });
    } finally {
      t.quitAllBots();
      await stopStub(t, original);
    }
  },
});

async function fileChatReport(t: ScenarioContext, target: TestBot, reporter: TestBot): Promise<string> {
  target.chat(`you are all useless trash players ${marker("report")}`);
  await sleep(CHAT_CAPTURE_MS);
  const messages = (await reporter.runCommand(`/chatreport ${target.username}`, { expect: REPORT_TICKET_ID, timeoutMs: TICKET_MESSAGE_MS })).map((message) => message.text);
  const ticketId = messages.map((text) => REPORT_TICKET_ID.exec(text)?.[1]).find((id) => id !== undefined);
  if (ticketId !== undefined) return ticketId;
  t.evidence("the reporter's last messages", messages.slice(-REPORTER_MESSAGES_KEPT));
  throw new Error(`${reporter.username} saw no ticket id within ${String(TICKET_MESSAGE_MS / 1000)} seconds of /chatreport`);
}

async function awaitAnalysis(t: ScenarioContext, ticketId: string): Promise<boolean> {
  const deadline = Date.now() + ANALYSIS_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const ticket = (await expectOk(t, "GET", Endpoints.ticket(ticketId))).json;
    if (jsonString(jsonField(ticket, "aiAnalysis"), "analysis") !== null) return true;
    await sleep(POLL_MS);
  }
  return false;
}

interface Measured<T> {
  value: T;
  samples: readonly TimedLoad[];
}

async function unlessHostContended<T>(t: ScenarioContext, measure: () => Promise<T>): Promise<Measured<T> | null> {
  const watch = await HostLoadWatch.start(await scenarioProcesses(t, t.coreServer));
  try {
    const value = await measure();
    return { value, samples: await watch.stop() };
  } catch (error) {
    const failedAt = Date.now();
    if (error instanceof StepFailure || !contendedBefore(await watch.stop(), failedAt)) throw error;
    t.inconclusive(`${errorMessage(error)}, ${HOST_CONTENDED}`);
    return null;
  } finally {
    t.evidence("host load", await watch.stop());
  }
}

function checkUnlessContended(t: ScenarioContext, name: string, holds: boolean, contended: boolean, evidence: unknown): void {
  if (holds || !contended) {
    t.check(name, holds, evidence);
    return;
  }
  t.evidence(name, evidence);
  t.inconclusive(`not met: ${name}, ${HOST_CONTENDED}`);
}

interface ChatUnderLoad {
  sent: ReadonlyMap<string, readonly string[]>;
  perSecond: number;
  endedAtMs: number;
}

async function chatUnderLoad(players: readonly TestBot[]): Promise<ChatUnderLoad> {
  const sent = new Map<string, string[]>();
  const startedAtMs = Date.now();
  let count = 0;
  for await (const index of steadyPace(LOAD_PACE)) {
    const player = players[index % players.length];
    if (player === undefined) throw new Error("nobody is there to chat");
    const line = index + 1;
    const text = line % LOAD_FLAG_EVERY === 0 ? `load ${FLAG_WORD} ${String(line)} ${marker("f")}` : `load ${String(line)} ${marker("l")}`;
    player.chat(text);
    sent.set(player.username, [...(sent.get(player.username) ?? []), text]);
    count += 1;
  }
  const endedAtMs = Date.now();
  return { sent, perSecond: achievedPerSecond(count, endedAtMs - startedAtMs, LOAD_PACE), endedAtMs };
}

interface ReportUnderLoad {
  analyzed: boolean;
  contentionExcuses: boolean;
  detail: string;
  endedAtMs: number;
}

async function reportUnderLoad(t: ScenarioContext, target: TestBot, reporter: TestBot): Promise<ReportUnderLoad> {
  try {
    await sleep(LOAD_REPORT_AT_MS);
    const ticketId = await fileChatReport(t, target, reporter);
    const analyzed = await awaitAnalysis(t, ticketId);
    return { analyzed, contentionExcuses: true, detail: `ticket ${ticketId}`, endedAtMs: Date.now() };
  } catch (error) {
    return { analyzed: false, contentionExcuses: !(error instanceof StepFailure), detail: errorMessage(error), endedAtMs: Date.now() };
  }
}

async function liveModelCalls(stub: AiStub): Promise<number> {
  return (await stub.requests()).filter((request) => request.model === LIVE_MODEL).length;
}

interface QueueProbe {
  episodes: number;
  endedAtMs: number;
  waitedMs: number;
}

async function probeQueue(t: ScenarioContext, newcomer: TestBot): Promise<QueueProbe> {
  const sentAtMs = Date.now();
  newcomer.chat(`first words with ${FLAG_WORD} ${marker("queue")}`);
  const ticketId = await findAutomodTicket(t, newcomer.username, QUEUE_TIMEOUT_MS);
  const episodes = ticketId === null ? 0 : (await episodesOf(t, ticketId)).length;
  const endedAtMs = Date.now();
  return { episodes, endedAtMs, waitedMs: endedAtMs - sentAtMs };
}

export const liveLoad = defineScenario({
  name: "live-load",
  description: "thirty-eight of forty players chatting twenty lines a second for ten minutes with rules and escalation on keep every line logged, drop nothing, keep the ladder normal, leave a chat report analyzed on time, and leave no queue behind for a player who first chats afterwards",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  exclusive: "load",
  async run(t: ScenarioContext) {
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
    try {
      const stub = await t.step("the AI stub starts", async () => AiStub.start(t.env.state.project), { timeoutMs: CASE_TIMEOUT_MS });
      await t.step("rules, escalation, and report review are on and live moderation observes chat", async () => {
        await configureEscalation(t, stub);
        await setPolicy(t, { rules: flagRulesWith(...HARNESS_RULES.termLists) });
        await offerChatAbuse(t, { enableAIReview: true });
      });
      const players = await t.step("the players join", async () => {
        const bots: TestBot[] = [];
        for (let index = 0; index < LOAD_PLAYERS; index += 1) bots.push(await t.bot(t.playerName(`Load${String(index)}`)));
        return bots;
      }, { timeoutMs: CASE_TIMEOUT_MS * 2 });
      const [reporter, target, ...chatters] = players;
      const first = chatters[0];
      t.require(reporter !== undefined && target !== undefined && first !== undefined, "too few players joined");
      await t.step("the core loads the rules", async () => awaitRulesLoaded(t, first), { timeoutMs: RULES_PICKUP_MS + 30_000 });

      const load = await t.step(`the players chat ${String(LOAD_PACE.perSecond)} lines a second for ten minutes`, async () =>
        unlessHostContended(t, async () => {
          const [chat, report] = await Promise.all([chatUnderLoad(chatters), reportUnderLoad(t, target, reporter)]);
          await setPolicy(t, { raid: NO_RAID });
          const [queue, escalations] = await Promise.all([probeQueue(t, reporter), liveModelCalls(stub)]);
          return { chat, report, queue, escalations };
        }),
      { timeoutMs: LOAD_PACE.durationMs + CASE_TIMEOUT_MS });
      if (load === null) return;
      const { value: { chat, report, queue, escalations }, samples } = load;

      await t.step("every line is logged, nothing was dropped, and the ladder stayed normal", async () => {
        for (const [player, lines] of chat.sent) await awaitEveryLineLogged(t, player, lines);
        const health = (await expectOk(t, "GET", LiveEndpoints.health)).json;
        t.evidence("health", health);
        t.check("no line was dropped", Number(jsonField(health, "droppedLinesLastHour") ?? 0) === 0, health);
        t.check("the ladder is normal", jsonString(health, "ladder") === LiveLadderStates.normal, health);
        t.check("chat logging is available", jsonField(health, "chatLoggingAvailable") === true, health);
        t.check(`the live model was asked under load (${String(escalations)} calls)`, escalations > 0);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("the load kept its rate, the chat report was analyzed in its normal time, and no queue was left behind", () => {
        const duringChat = samples.filter((sample) => sample.atMs <= chat.endedAtMs).map((sample) => sample.load);
        checkUnlessContended(t, `the players sent at least ${String(LOAD_MIN_PER_SECOND)} lines a second (${chat.perSecond.toFixed(2)})`,
          chat.perSecond >= LOAD_MIN_PER_SECOND, oftenContended(duringChat), { perSecond: chat.perSecond });
        checkUnlessContended(t, `the report received its AI analysis within ${String(ANALYSIS_TIMEOUT_MS / 1000)} seconds`,
          report.analyzed, report.contentionExcuses && contendedBefore(samples, report.endedAtMs), report);
        checkUnlessContended(t, `a player who first chats after the load gets an automod episode within ${String(QUEUE_TIMEOUT_MS / 1000)} seconds`,
          queue.episodes > 0, contendedBefore(samples, queue.endedAtMs), queue);
      });
    } finally {
      t.quitAllBots();
      await stopStub(t, original);
    }
  },
});
