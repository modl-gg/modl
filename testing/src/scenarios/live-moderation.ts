import { AiEndpoints } from "../lib/ai-contract";
import { AiStub } from "../lib/ai-stub";
import type { CapturedMessage, TestBot } from "../lib/bots/bot";
import { Endpoints, REPORT_TICKET_ID } from "../lib/contract";
import { contendedBefore, HostLoadWatch } from "../lib/host-load-watch";
import { apiErrorCode, HttpStatus, jsonArray, jsonField, jsonString, retryAfterSeconds, type HttpMethod, type HttpResult } from "../lib/http";
import {
  AUTOMOD_SUBJECT,
  AutomodDecisions,
  LiveChatModes,
  LiveEndpoints,
  LiveErrors,
  LiveLadderStates,
  LiveMatchModes,
  LiveOutcomeModes,
  LivePlayerTexts,
  LiveRuleActions,
  LiveStaffTexts,
} from "../lib/live-contract";
import { TOPOLOGY_NAMES } from "../lib/state";
import { errorMessage, offlineUuid, sleep } from "../lib/util";
import { COVERAGE, defineScenario, StepFailure, type ScenarioContext } from "./framework";
import { linkedOwnerBot, ownerSession, scenarioProcesses } from "./support";

const BLOCK_WORD = "harnessblockterm";
const WARN_WORD = "harnesswarnterm";
const FLAG_WORD = "harnessflagterm";
const REGEX_SAMPLE = "harness417code";
const RULES_PICKUP_MS = 45_000;
const DELIVERY_MS = 3000;
const LOG_UPLOAD_MS = 20_000;
const EPISODE_TIMEOUT_MS = 150_000;
const RAID_TIMEOUT_MS = 60_000;
const POLL_MS = 1000;
const DEFAULT_RETRY_AFTER_SECONDS = 5;
const CASE_TIMEOUT_MS = 240_000;
const CHAT_ABUSE = "6";
const RAID_LINE = `join the ${FLAG_WORD} raid server right now everyone`;
const RAIDERS = 5;
const SEED_PLAYERS = 11;
const SEED_ROUNDS = 5;
const LOAD_PLAYERS = 40;
const LOAD_LINES_PER_SECOND = 20;
const LOAD_DURATION_MS = 600_000;
const LOAD_FLAG_EVERY = 50;
const LOAD_REPORT_AT_MS = 300_000;
const ANALYSIS_TIMEOUT_MS = 30_000;
const CHAT_CAPTURE_MS = 1500;
const REPORTER_MESSAGES_KEPT = 20;
const ROOMY_ESCALATION = {
  enabled: true,
  limits: { callsPerHour: 1000, callsPerDay: 10_000, tokensPerDay: 10_000_000, concurrentCalls: 2, playerCooldownSeconds: 0 },
  contextLines: 20,
  contextSeconds: 120,
};
const LIVE_MODEL = "stub-violation";
const SEEDING_IS_NO_RAID = {
  flaggedSharePercent: 100,
  flaggedFloorPlayers: 1000,
  flaggedWindowSeconds: 10,
  repeatMinCharacters: 256,
  repeatPlayers: 100,
  repeatWindowSeconds: 5,
};
const FLAG_RULES = { termLists: [termList("harness-flag", LiveRuleActions.flag, FLAG_WORD)], allowTerms: [], regexRules: [] };

interface OriginalLive {
  data: unknown;
}

async function send(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await t.instance.api(path, { method, json, timeoutMs: 60_000 });
  if (result.status !== HttpStatus.tooManyRequests) return result;
  await sleep((retryAfterSeconds(result) ?? DEFAULT_RETRY_AFTER_SECONDS) * 1000);
  return t.instance.api(path, { method, json, timeoutMs: 60_000 });
}

async function expectOk(t: ScenarioContext, method: HttpMethod, path: string, json?: unknown): Promise<HttpResult> {
  const result = await send(t, method, path, json);
  t.require(result.status === HttpStatus.ok || result.status === HttpStatus.noContent,
    `${method} ${path} returned ${result.status}: ${result.text.slice(0, 400)}`);
  return result;
}

function versionOf(envelope: unknown): number {
  return Number(jsonField(jsonField(envelope, "_meta"), "version") ?? 0);
}

async function liveSettings(t: ScenarioContext): Promise<unknown> {
  return (await expectOk(t, "GET", LiveEndpoints.settings)).json;
}

async function putPolicy(t: ScenarioContext, policy: object): Promise<HttpResult> {
  const current = await liveSettings(t);
  return send(t, "PUT", LiveEndpoints.settings, { expectedVersion: versionOf(current), ...policy });
}

async function setPolicy(t: ScenarioContext, policy: object): Promise<void> {
  const result = await putPolicy(t, policy);
  t.require(result.status === HttpStatus.ok, `saving the live moderation policy returned ${result.status}: ${result.text.slice(0, 400)}`);
}

async function setChatMode(t: ScenarioContext, chatMode: string): Promise<void> {
  const current = await liveSettings(t);
  await expectOk(t, "PUT", LiveEndpoints.dataFlow, { expectedVersion: versionOf(current), chatMode });
}

async function readOriginal(t: ScenarioContext): Promise<OriginalLive> {
  await ownerSession(t);
  return { data: jsonField(await liveSettings(t), "data") };
}

async function restore(t: ScenarioContext, original: OriginalLive): Promise<void> {
  const data = original.data;
  await setPolicy(t, {
    rules: jsonField(data, "rules") ?? {},
    escalation: jsonField(data, "escalation") ?? {},
    outcomes: jsonField(data, "outcomes") ?? {},
    raid: jsonField(data, "raid") ?? {},
  });
  await setChatMode(t, jsonString(data, "chatMode") ?? LiveChatModes.off);
}

function termList(id: string, action: string, term: string, outcomeTarget?: string): object {
  return { id, matchMode: LiveMatchModes.wholeWord, action, terms: [term], ...(outcomeTarget === undefined ? {} : { outcomeTarget }) };
}

const HARNESS_RULES = {
  termLists: [termList("harness-block", LiveRuleActions.block, BLOCK_WORD), termList("harness-warn", LiveRuleActions.warn, WARN_WORD)],
  allowTerms: [],
  regexRules: [{ id: "harness-regex", pattern: "harness[0-9]{3}code", action: LiveRuleActions.block }],
};

function marker(prefix: string): string {
  return `${prefix}${Date.now().toString(36)}`;
}

async function received(t: ScenarioContext, observer: TestBot, since: number, text: string): Promise<boolean> {
  await t.sleep(DELIVERY_MS);
  return observer.messagesSince(since).some((message) => message.text.includes(text));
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
  const result = await t.instance.apiWithCredentials(LiveEndpoints.chatLogs(offlineUuid(player)), { auth: "api-key" });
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
        t.check("the observer receives the line", await received(t, observer, observerSince, line));
        t.check("the speaker gets no rule message",
          !speaker.messagesSince(speakerSince).some((message) => LivePlayerTexts.blocked.test(message.text) || LivePlayerTexts.warned.test(message.text)));
      });

      await t.step("a private message with a blocked term is not sent", async () => {
        const text = `${BLOCK_WORD} ${marker("pm")}`;
        const speakerSince = speaker.lastSeq;
        const observerSince = observer.lastSeq;
        speaker.chat(`/msg ${observer.username} ${text}`);
        const told = await speaker.awaitMessage(LivePlayerTexts.blocked, 8000, speakerSince).then(() => true, () => false);
        t.evidence("speaker messages", speaker.messagesSince(speakerSince).map((message) => message.text));
        t.check("the speaker is told the message was not sent", told);
        t.check("the observer does not receive it", !(await received(t, observer, observerSince, text)));
      });

      await t.step("a clean private message is delivered", async () => {
        const text = marker("pmclean");
        const observerSince = observer.lastSeq;
        speaker.chat(`/msg ${observer.username} ${text}`);
        t.check("the observer receives it", await received(t, observer, observerSince, text));
      });
    } finally {
      t.quitAllBots();
      await t.step("the live moderation settings are restored", async () => restore(t, original), { allowConsoleErrors: true });
    }
  },
});

async function connectStub(t: ScenarioContext, stub: AiStub): Promise<void> {
  await expectOk(t, "PUT", AiEndpoints.connection("custom"), {
    baseUrl: stub.baseUrl,
    apiKey: stub.key,
    model: "stub-clean",
    liveModel: LIVE_MODEL,
    activate: true,
  });
  await offerChatAbuse(t, {});
}

async function offerChatAbuse(t: ScenarioContext, moderation: object): Promise<void> {
  const current = (await expectOk(t, "GET", AiEndpoints.moderation)).json;
  await expectOk(t, "PATCH", AiEndpoints.moderation, {
    ...moderation,
    expectedVersion: jsonField(current, "version") ?? 0,
    aiPunishmentConfigs: {
      [CHAT_ABUSE]: { id: CHAT_ABUSE, name: "Chat Abuse", aiDescription: "Spamming, profanity or abusive language", enabled: true },
    },
  });
}

async function configureEscalation(t: ScenarioContext, stub: AiStub, raid?: object): Promise<void> {
  await connectStub(t, stub);
  await setPolicy(t, {
    rules: FLAG_RULES,
    escalation: ROOMY_ESCALATION,
    outcomes: { rules: [{ outcomeTarget: CHAT_ABUSE, mode: LiveOutcomeModes.flag }], alerts: [], automodTicketsPerDay: 1000, automodWebhook: false },
    ...(raid === undefined ? {} : { raid }),
  });
  await setChatMode(t, LiveChatModes.observe);
}

async function stopStub(t: ScenarioContext, original: OriginalLive): Promise<void> {
  try {
    await t.step("the settings are restored", async () => {
      await restore(t, original);
      await send(t, "DELETE", AiEndpoints.connection("custom"));
    }, { allowConsoleErrors: true });
  } finally {
    await AiStub.stop(t.env.state.project);
  }
}

async function automodTicket(t: ScenarioContext, player: string): Promise<string> {
  const id = await findAutomodTicket(t, player, EPISODE_TIMEOUT_MS);
  return id ?? t.fail(`no automod ticket was opened for ${player}`);
}

async function findAutomodTicket(t: ScenarioContext, player: string, timeoutMs: number): Promise<string | null> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const result = await expectOk(t, "GET", LiveEndpoints.playerTickets(offlineUuid(player)));
    const ticket = jsonArray(result.json, "tickets").find((candidate) => jsonString(candidate, "subject") === AUTOMOD_SUBJECT(player));
    const id = jsonString(ticket, "id");
    if (id !== null) return id;
    await sleep(POLL_MS * 3);
  }
  return null;
}

async function awaitEpisodes(t: ScenarioContext, ticketId: string, count: number): Promise<unknown[]> {
  const deadline = Date.now() + EPISODE_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const episodes = await episodesOf(t, ticketId);
    if (episodes.length >= count) return episodes;
    await sleep(POLL_MS * 3);
  }
  return t.fail(`ticket ${ticketId} never reached ${String(count)} episodes`);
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

async function episodesOf(t: ScenarioContext, ticketId: string): Promise<unknown[]> {
  return jsonArray((await expectOk(t, "GET", LiveEndpoints.episodes(ticketId))).json, "episodes");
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
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
    try {
      const stub = await t.step("the AI stub starts", async () => AiStub.start(t.env.state.project), { timeoutMs: CASE_TIMEOUT_MS });
      await t.step("escalation is configured and live moderation observes chat", async () => configureEscalation(t, stub, SEEDING_IS_NO_RAID));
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
          rules: { ...FLAG_RULES, termLists: [...FLAG_RULES.termLists, termList("harness-extra", LiveRuleActions.flag, "harnessextraterm")] },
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

async function awaitTicketMessage(t: ScenarioContext, reporter: TestBot, since: number): Promise<CapturedMessage> {
  try {
    return await reporter.awaitMessage(REPORT_TICKET_ID, 20_000, since);
  } catch (error) {
    t.evidence("the reporter's last messages", reporter.messagesSince(since).slice(-REPORTER_MESSAGES_KEPT).map((message) => message.text));
    throw error;
  }
}

async function fileChatReport(t: ScenarioContext, target: TestBot, reporter: TestBot): Promise<string> {
  target.chat(`you are all useless trash players ${marker("report")}`);
  await sleep(CHAT_CAPTURE_MS);
  const since = reporter.lastSeq;
  await reporter.runCommand(`/chatreport ${target.username}`);
  const message = await awaitTicketMessage(t, reporter, since);
  const ticketId = REPORT_TICKET_ID.exec(message.text)?.[1];
  t.require(ticketId, `no ticket id in "${message.text}"`);
  return ticketId;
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

interface LoadOutcome {
  lastLines: Map<string, string>;
  reportAnalyzed: boolean;
}

async function unlessHostContended<T>(t: ScenarioContext, measure: () => Promise<T>): Promise<T | null> {
  const watch = await HostLoadWatch.start(await scenarioProcesses(t, t.coreServer));
  try {
    return await measure();
  } catch (error) {
    const failedAt = Date.now();
    const samples = await watch.stop();
    t.evidence("host load", samples);
    if (error instanceof StepFailure || !contendedBefore(samples, failedAt)) throw error;
    t.inconclusive(`${errorMessage(error)}, while processes outside this scenario kept at least half the CPUs busy`);
    return null;
  } finally {
    await watch.stop();
  }
}

async function chatUnderLoad(players: readonly TestBot[], reporting: () => Promise<boolean>): Promise<LoadOutcome> {
  const last = new Map<string, string>();
  const intervalMs = Math.round((1000 * players.length) / LOAD_LINES_PER_SECOND);
  const started = Date.now();
  let reported = false;
  let reportAnalyzed = false;
  let line = 0;
  while (Date.now() - started < LOAD_DURATION_MS) {
    for (const player of players) {
      line += 1;
      const text = line % LOAD_FLAG_EVERY === 0 ? `load ${FLAG_WORD} ${marker("f")}` : `load ${String(line)} ${marker("l")}`;
      player.chat(text);
      last.set(player.username, text);
      await sleep(intervalMs / players.length);
    }
    if (!reported && Date.now() - started >= LOAD_REPORT_AT_MS) {
      reported = true;
      reportAnalyzed = await reporting();
    }
  }
  return { lastLines: last, reportAnalyzed };
}

export const liveLoad = defineScenario({
  name: "live-load",
  description: "forty players chatting twenty lines a second for ten minutes with rules and escalation on keep every line logged, drop nothing, keep the ladder normal, and leave a chat report analyzed on time",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  exclusive: true,
  async run(t: ScenarioContext) {
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
    try {
      const stub = await t.step("the AI stub starts", async () => AiStub.start(t.env.state.project), { timeoutMs: CASE_TIMEOUT_MS });
      await t.step("rules, escalation, and report review are on and live moderation observes chat", async () => {
        await configureEscalation(t, stub);
        await setPolicy(t, { rules: { ...FLAG_RULES, termLists: [...FLAG_RULES.termLists, ...HARNESS_RULES.termLists] } });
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

      const load = await t.step(`the players chat ${String(LOAD_LINES_PER_SECOND)} lines a second for ten minutes`, async () =>
        unlessHostContended(t, async () => chatUnderLoad(chatters, async () => awaitAnalysis(t, await fileChatReport(t, target, reporter)))),
      { timeoutMs: LOAD_DURATION_MS + CASE_TIMEOUT_MS });
      if (load === null) return;

      await t.step("a chat report filed under load is analyzed in its normal time", async () => {
        t.check(`the report received its AI analysis within ${String(ANALYSIS_TIMEOUT_MS / 1000)} seconds`, load.reportAnalyzed);
        const escalations = (await stub.requests()).filter((request) => request.model === LIVE_MODEL).length;
        t.check(`the live model was asked under load (${String(escalations)} calls)`, escalations > 0);
      });

      await t.step("every last line is logged, nothing was dropped, and the ladder stayed normal", async () => {
        for (const [player, line] of load.lastLines) await awaitLoggedLine(t, player, line);
        const health = (await expectOk(t, "GET", LiveEndpoints.health)).json;
        t.evidence("health", health);
        t.check("no line was dropped", Number(jsonField(health, "droppedLinesLastHour") ?? 0) === 0, health);
        t.check("the ladder is normal", jsonString(health, "ladder") === LiveLadderStates.normal, health);
        t.check("chat logging is available", jsonField(health, "chatLoggingAvailable") === true, health);
      }, { timeoutMs: CASE_TIMEOUT_MS });
    } finally {
      t.quitAllBots();
      await stopStub(t, original);
    }
  },
});
