import { ConsoleCommands, PARDON_SUCCESS, VoiceScopes, punishmentIssued } from "../../lib/contract/contract";
import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { chatSettlesTo } from "../chat-probe";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";

const RULE_CHANGE_TYPE = "HarnessRuleChange";
const RESYNC_MS = 15_000;

export const voiceMuteRuleChange = defineScenario({
  name: "voice-mute-rule-change",
  description: "changing a mute type between chat and voice and voice only applies to a muted player who stays online",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.referenceLine,
  async run(t: ScenarioContext) {
    const targetName = t.playerName("Rule");
    const target = await t.step("the target joins", async () => t.bot(targetName));
    const observer = await t.step("an observer joins", async () => t.bot(t.playerName("Obs")));
    const ordinal = await t.step("a chat and voice mute type exists", async () =>
      t.instance.ensureMuteType(RULE_CHANGE_TYPE, VoiceScopes.chatAndVoice));

    await t.step("the target gets a chat and voice mute", async () => {
      const deadline = Date.now() + 60_000;
      let issued = false;
      while (!issued && Date.now() < deadline) {
        const result = await t.consoleRun(ConsoleCommands.punish(targetName, RULE_CHANGE_TYPE, "harness rule change"), {
          expect: punishmentIssued(RULE_CHANGE_TYPE, targetName),
          timeoutMs: 10_000,
        });
        issued = result.matched !== null;
        if (!issued) await t.sleep(3000);
      }
      t.require(issued, `the console never issued ${RULE_CHANGE_TYPE} for ${targetName}`);
      t.check("the target's chat is blocked", await chatSettlesTo(t, target, observer, "refused", RESYNC_MS));
    });

    await t.step("switching the type to voice only reopens chat without a reconnect", async () => {
      await t.instance.setMuteTypeScope(ordinal, VoiceScopes.voice);
      t.check("the target's chat reaches the observer again", await chatSettlesTo(t, target, observer, "delivered", RESYNC_MS));
    });

    await t.step("switching it back blocks chat again", async () => {
      await t.instance.setMuteTypeScope(ordinal, VoiceScopes.chatAndVoice);
      t.check("the target's chat is blocked again", await chatSettlesTo(t, target, observer, "refused", RESYNC_MS));
    });

    await t.step("unmute restores chat", async () => {
      await t.consoleExpect(ConsoleCommands.unmute(targetName), PARDON_SUCCESS);
      t.check("the target's chat reaches the observer", await chatSettlesTo(t, target, observer, "delivered", RESYNC_MS));
    });
  },
});
