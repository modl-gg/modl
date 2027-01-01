import type { TestBot } from "../../lib/bot/bot";
import { ConsoleCommands, PARDON_SUCCESS, PlayerNotices, UNSTARTED_PUNISHMENT_STATUS, VoiceScopes, publicPunishmentNotice, punishmentIssued } from "../../lib/contract/contract";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { awaitChatFence, chatSettlesTo, hasReceived, probeChat, toldMuted } from "../chat-probe";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { punishmentsOf, type PlayerPunishment } from "./punishment-support";

const TAKES_EFFECT_MS = 2000;
const AT_ONCE_MS = 500;
const START_POLL_MS = 100;
const TYPE_RETRY_MS = 1000;
const TYPE_UNKNOWN = /Invalid punishment type|Punishment types not loaded/;
const VOICE_ONLY_TYPE = "HarnessVoiceOnly";
const CHAT_ONLY_TYPE = "HarnessChatOnly";
const TYPE_PICKUP_MS = 60_000;
const MUTED_COMMAND = "/me ";
const COMMANDS_AT_ONCE = 2;
const COMMAND_ANSWER_MS = 5000;
const PADDING = "   ";

async function issueOnceTypeIsKnown(t: ScenarioContext, target: string, type: string): Promise<boolean> {
  const deadline = Date.now() + TYPE_PICKUP_MS;
  while (Date.now() < deadline) {
    const issued = punishmentIssued(type, target);
    const result = await t.consoleRun(ConsoleCommands.punish(target, type, `harness ${type} mute`), {
      expect: new RegExp(`${issued.source}|${TYPE_UNKNOWN.source}`, "i"),
      timeoutMs: 10_000,
    });
    if (result.matched !== null && issued.test(result.matched)) return true;
    await t.sleep(TYPE_RETRY_MS);
  }
  return false;
}

async function startedMute(t: ScenarioContext, player: string, wanted: (mute: PlayerPunishment) => boolean, timeoutMs: number): Promise<PlayerPunishment | undefined> {
  const deadline = Date.now() + timeoutMs;
  for (;;) {
    const mute = (await punishmentsOf(t, player)).find(wanted);
    if (mute?.data.active === true || Date.now() >= deadline) return mute;
    await t.sleep(START_POLL_MS);
  }
}

function muteNotices(bot: TestBot, since: number): string[] {
  return bot.messagesSince(since).map((message) => message.text).filter((text) => toldMuted([text]));
}

async function awaitMuteNotices(t: ScenarioContext, bot: TestBot, since: number, count: number): Promise<string[]> {
  const deadline = Date.now() + COMMAND_ANSWER_MS;
  while (muteNotices(bot, since).length < count && Date.now() < deadline) await t.sleep(START_POLL_MS);
  return muteNotices(bot, since);
}

export const muteChat = defineScenario({
  name: "mute-chat",
  description: "a console mute blocks the target's chat in realtime, also with spaces around it, and every muted command when several arrive at once; unmute restores it; a voice-only mute leaves chat open and starts beside a running chat-only mute",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const targetName = t.playerName("Hush");
    const target = await t.step("the target joins", async () => t.bot(targetName));
    const observer = await t.step("an observer joins", async () => t.bot(t.playerName("Obs")));

    await t.step("chat works before the mute", async () => {
      t.check("observer sees the target's chat", await probeChat(t, target, observer) === "delivered");
      await awaitChatFence(t, target, observer, observer.lastSeq, `me-${Date.now().toString(36)}`, MUTED_COMMAND);
    });

    await t.step("a console mute is applied and the online target is told at once", async () => {
      const targetSince = target.lastSeq;
      const observerSince = observer.lastSeq;
      await t.consoleExpect(ConsoleCommands.mute(targetName, "harness e2e mute"), punishmentIssued("mute", targetName));
      const notice = await target.awaitMessage(PlayerNotices.muted, 10_000, targetSince).catch(() => null);
      t.evidence("target chat", target.messagesSince(targetSince).map((message) => message.text));
      t.check("the target gets the mute notice without chatting", notice !== null);
      const announcement = await observer.awaitMessage(publicPunishmentNotice(targetName, "muted"), 10_000, observerSince).catch(() => null);
      t.evidence("observer chat", observer.messagesSince(observerSince).map((message) => message.text));
      t.check("every online player sees the public mute announcement", announcement !== null);
    });

    await t.step("the muted player's chat is blocked", async () => {
      const targetSince = target.lastSeq;
      const outcome = await probeChat(t, target, observer);
      t.check("observer does not receive the muted message", outcome === "refused", { outcome });
      const notices = target.messagesSince(targetSince).map((message) => message.text);
      t.expectMatch("the target is told they are muted", notices, PlayerNotices.muted);
    });

    await t.step("spaces around a line do not carry it past the mute", async () => {
      t.check("observer does not receive the padded message", await probeChat(t, target, observer, PADDING) === "refused");
    });

    await t.step("muted commands sent at the same moment are all blocked", async () => {
      const id = Date.now().toString(36);
      const observerSince = observer.lastSeq;
      const targetSince = target.lastSeq;
      const markers = Array.from({ length: COMMANDS_AT_ONCE }, (_, index) => `burst-${id}-${String(index)}`);
      target.chatInTheSameMillisecond(markers.map((marker) => `${MUTED_COMMAND}${marker}`));
      await awaitMuteNotices(t, target, targetSince, COMMANDS_AT_ONCE);
      await awaitChatFence(t, observer, observer, observerSince, `fence-${id}`);
      const leaked = markers.filter((marker) => hasReceived(observer, observerSince, marker));
      t.check("the observer receives none of the commands", leaked.length === 0, leaked);
      const notices = muteNotices(target, targetSince);
      t.check("the target is told once for each command", notices.length === COMMANDS_AT_ONCE, notices);
    });

    await t.step("unmute restores chat", async () => {
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
      t.check("observer sees the target's chat again", await chatSettlesTo(t, target, observer, "delivered", TAKES_EFFECT_MS));
    });

    await t.step("a voice-only mute leaves chat open", async () => {
      const ordinal = await t.instance.ensureMuteType(VOICE_ONLY_TYPE, VoiceScopes.voice);
      t.evidence("voice-only type", { name: VOICE_ONLY_TYPE, ordinal });
      t.require(await issueOnceTypeIsKnown(t, targetName, VOICE_ONLY_TYPE), `the console never issued ${VOICE_ONLY_TYPE} for ${targetName}`);
      const inForce = await startedMute(t, targetName, (mute) => mute.type === VOICE_ONLY_TYPE && mute.data.active, TAKES_EFFECT_MS);
      t.require(inForce !== undefined, `the ${VOICE_ONLY_TYPE} mute of ${targetName} did not start within ${String(TAKES_EFFECT_MS)}ms`);
      const targetSince = target.lastSeq;
      t.check("observer still sees the target's chat", await probeChat(t, target, observer) === "delivered");
      t.evidence("target chat", target.messagesSince(targetSince).map((message) => message.text));
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
    });

    await t.step("a voice-only mute issued while a chat-only mute is in force starts at once", async () => {
      await t.instance.ensureMuteType(CHAT_ONLY_TYPE, VoiceScopes.chat);
      await t.instance.ensureMuteType(VOICE_ONLY_TYPE, VoiceScopes.voice);
      const targetSince = target.lastSeq;
      t.require(await issueOnceTypeIsKnown(t, targetName, CHAT_ONLY_TYPE), `the console never issued ${CHAT_ONLY_TYPE} for ${targetName}`);
      const probeBy = Date.now() + TAKES_EFFECT_MS;
      const chatOnly = await startedMute(t, targetName, (mute) => mute.type === CHAT_ONLY_TYPE && mute.data.active, TAKES_EFFECT_MS);
      t.require(chatOnly !== undefined, `the ${CHAT_ONLY_TYPE} mute of ${targetName} did not start within ${String(TAKES_EFFECT_MS)}ms`);
      await target.awaitMessage(PlayerNotices.muted, probeBy - Date.now(), targetSince).catch(() => null);
      t.check("the chat-only mute blocks chat", await probeChat(t, target, observer) === "refused");
      const earlier = new Set((await punishmentsOf(t, targetName)).map((mute) => mute.id));
      t.require(await issueOnceTypeIsKnown(t, targetName, VOICE_ONLY_TYPE), `the console never issued ${VOICE_ONLY_TYPE} for ${targetName}`);
      const issuedAt = Date.now();
      const voiceOnly = await startedMute(t, targetName, (mute) => mute.type === VOICE_ONLY_TYPE && !earlier.has(mute.id), AT_ONCE_MS);
      t.evidence("the new voice-only mute", { voiceOnly, ms: Date.now() - issuedAt });
      t.require(voiceOnly !== undefined, `the profile of ${targetName} lists no new ${VOICE_ONLY_TYPE} mute`);
      t.check("the voice-only mute is in force", voiceOnly.data.active, voiceOnly);
      t.check("the voice-only mute does not wait behind the chat-only mute", voiceOnly.data.status !== UNSTARTED_PUNISHMENT_STATUS, voiceOnly);
      t.check("chat stays blocked by the chat-only mute", await probeChat(t, target, observer) === "refused");
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
      t.check("unmute lifts both mutes", await chatSettlesTo(t, target, observer, "delivered", TAKES_EFFECT_MS));
    });
  },
});
