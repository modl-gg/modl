import { TOPOLOGY_NAMES } from "../../lib/environment/state";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";

export const cleanHandover = defineScenario({
  name: "clean-handover",
  description: "the servers whose settings a scenario put back run on them before the environment is left running",
  topologies: TOPOLOGY_NAMES,
  coverage: COVERAGE.everywhere,
  async run(t: ScenarioContext) {
    await t.step("no server still runs on settings that were put back", () => {
      const owed = t.env.owedRestarts();
      t.check("no restart is owed", owed.length === 0, owed);
    });
  },
});
