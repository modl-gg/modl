import { ConsoleCommands, PARDON_SUCCESS, PlayerNotices, VoiceScopes, publicPunishmentNotice, punishmentIssued } from "../lib/contract";
import type { TestBot } from "../lib/bots/bot";
import { TOPOLOGY_NAMES } from "../lib/state";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

async function observerSees(t: ScenarioContext, speaker: TestBot, observer: TestBot, marker: string): Promise<boolean> {
  const since = observer.lastSeq;
  speaker.chat(marker);
  await t.sleep(3000);
  return observer.messagesSince(since).some((message) => message.text.includes(marker));
}

const VOICE_ONLY_TYPE = "HarnessVoiceOnly";
const TYPE_PICKUP_MS = 60_000;

async function issueOnceTypeIsKnown(t: ScenarioContext, target: string): Promise<boolean> {
  const deadline = Date.now() + TYPE_PICKUP_MS;
  while (Date.now() < deadline) {
    const result = await t.consoleRun(ConsoleCommands.punish(target, VOICE_ONLY_TYPE, "harness voice only mute"), {
      expect: punishmentIssued(VOICE_ONLY_TYPE, target),
      timeoutMs: 10_000,
    });
    if (result.matched !== null) return true;
    await t.sleep(3000);
  }
  return false;
}

export const muteChat = defineScenario({
  name: "mute-chat",
  description: "a console mute blocks the target's chat in realtime; unmute restores it; a voice-only mute leaves chat open",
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
      t.require(await issueOnceTypeIsKnown(t, targetName), `the console never issued ${VOICE_ONLY_TYPE} for ${targetName}`);
      await t.sleep(2000);
      const targetSince = target.lastSeq;
      t.check("observer still sees the target's chat", await observerSees(t, target, observer, `voice-${Date.now().toString(36)}`));
      t.evidence("target chat", target.messagesSince(targetSince).map((message) => message.text));
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
    });
  },
});
