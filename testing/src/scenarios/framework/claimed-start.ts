import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

export const claimedStart = defineScenario({
  name: "claimed-start",
  description: "the servers connect and the setup finishes before the first scenario, without a console problem",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    await t.step("the instance is claimed and set up", async () => {
      const session = await t.instance.ensureOwnerSession();
      t.evidence("owner session", { path: session.path });
      t.check("the setup is finished", (await t.instance.completeOpenSteps()).completed);
    });
  },
});
