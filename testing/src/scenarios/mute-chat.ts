import { z } from "zod";
import { ConsoleCommands, Endpoints, PARDON_SUCCESS, PlayerNotices, UNSTARTED_PUNISHMENT_STATUS, VoiceScopes, publicPunishmentNotice, punishmentIssued } from "../lib/contract";
import type { TestBot } from "../lib/bots/bot";
import { HttpStatus } from "../lib/http";
import { TOPOLOGY_NAMES } from "../lib/state";
import { offlineUuid } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

async function observerSees(t: ScenarioContext, speaker: TestBot, observer: TestBot, marker: string): Promise<boolean> {
  const since = observer.lastSeq;
  speaker.chat(marker);
  await t.sleep(3000);
  return observer.messagesSince(since).some((message) => message.text.includes(marker));
}

const VOICE_ONLY_TYPE = "HarnessVoiceOnly";
const CHAT_ONLY_TYPE = "HarnessChatOnly";
const TYPE_PICKUP_MS = 60_000;

const playerMutes = z.object({
  profile: z.object({
    punishments: z.array(
      z.object({
        id: z.string(),
        type: z.string(),
        data: z.object({ active: z.boolean(), status: z.string().optional() }),
      }),
    ),
  }),
});

async function issueOnceTypeIsKnown(t: ScenarioContext, target: string, type: string): Promise<boolean> {
  const deadline = Date.now() + TYPE_PICKUP_MS;
  while (Date.now() < deadline) {
    const result = await t.consoleRun(ConsoleCommands.punish(target, type, `harness ${type} mute`), {
      expect: punishmentIssued(type, target),
      timeoutMs: 10_000,
    });
    if (result.matched !== null) return true;
    await t.sleep(3000);
  }
  return false;
}

async function mutesOf(t: ScenarioContext, player: string): Promise<z.infer<typeof playerMutes>["profile"]["punishments"]> {
  const result = await t.instance.apiWithCredentials(Endpoints.minecraftPlayer(offlineUuid(player)), { auth: "api-key" });
  t.require(result.status === HttpStatus.ok, `reading the punishments of ${player} failed`);
  return playerMutes.parse(result.json).profile.punishments;
}

export const muteChat = defineScenario({
  name: "mute-chat",
  description: "a console mute blocks the target's chat in realtime; unmute restores it; a voice-only mute leaves chat open and starts beside a running chat-only mute",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    const targetName = t.playerName("Mute");
    const target = await t.step("the target joins", async () => t.bot(targetName));
    const observer = await t.step("an observer joins", async () => t.bot(t.playerName("Obs")));

    await t.step("chat works before the mute", async () => {
      t.check("observer sees the target's chat", await observerSees(t, target, observer, `before-${Date.now().toString(36)}`));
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
      const marker = `muted-${Date.now().toString(36)}`;
      t.check("observer does not receive the muted message", !(await observerSees(t, target, observer, marker)), { marker });
      const notices = target.messagesSince(targetSince).map((message) => message.text);
      t.expectMatch("the target is told they are muted", notices, /mute/i);
    });

    await t.step("unmute restores chat", async () => {
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
      await t.sleep(2000);
      t.check("observer sees the target's chat again", await observerSees(t, target, observer, `after-${Date.now().toString(36)}`));
    });

    await t.step("a voice-only mute leaves chat open", async () => {
      const ordinal = await t.instance.ensureMuteType(VOICE_ONLY_TYPE, VoiceScopes.voice);
      t.evidence("voice-only type", { name: VOICE_ONLY_TYPE, ordinal });
      t.require(await issueOnceTypeIsKnown(t, targetName, VOICE_ONLY_TYPE), `the console never issued ${VOICE_ONLY_TYPE} for ${targetName}`);
      await t.sleep(2000);
      const targetSince = target.lastSeq;
      t.check("observer still sees the target's chat", await observerSees(t, target, observer, `voice-${Date.now().toString(36)}`));
      t.evidence("target chat", target.messagesSince(targetSince).map((message) => message.text));
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
    });

    await t.step("a voice-only mute issued while a chat-only mute is in force starts at once", async () => {
      await t.instance.ensureMuteType(CHAT_ONLY_TYPE, VoiceScopes.chat);
      await t.instance.ensureMuteType(VOICE_ONLY_TYPE, VoiceScopes.voice);
      t.require(await issueOnceTypeIsKnown(t, targetName, CHAT_ONLY_TYPE), `the console never issued ${CHAT_ONLY_TYPE} for ${targetName}`);
      await t.sleep(2000);
      t.check("the chat-only mute blocks chat", !(await observerSees(t, target, observer, `chat-only-${Date.now().toString(36)}`)));
      const earlier = new Set((await mutesOf(t, targetName)).map((mute) => mute.id));
      t.require(await issueOnceTypeIsKnown(t, targetName, VOICE_ONLY_TYPE), `the console never issued ${VOICE_ONLY_TYPE} for ${targetName}`);
      const mutes = await mutesOf(t, targetName);
      t.evidence("mutes", mutes);
      const voiceOnly = mutes.find((mute) => mute.type === VOICE_ONLY_TYPE && !earlier.has(mute.id));
      t.require(voiceOnly !== undefined, `the profile of ${targetName} lists no new ${VOICE_ONLY_TYPE} mute`);
      t.check("the voice-only mute is in force", voiceOnly.data.active, voiceOnly);
      t.check("the voice-only mute does not wait behind the chat-only mute", voiceOnly.data.status !== UNSTARTED_PUNISHMENT_STATUS, voiceOnly);
      t.check("chat stays blocked by the chat-only mute", !(await observerSees(t, target, observer, `both-${Date.now().toString(36)}`)));
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
      await t.sleep(2000);
      t.check("unmute lifts both mutes", await observerSees(t, target, observer, `cleared-${Date.now().toString(36)}`));
    });
  },
});
