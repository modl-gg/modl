import { join } from "node:path";
import { installerArtifact } from "../lib/forge-artifacts";
import { ForgeFamilyBuild } from "../lib/forge-servers";
import { VanillaTraits } from "../lib/mod-servers";
import { MOD_TARGETS } from "../lib/mod-targets";
import { RUNTIME_DIR } from "../lib/paths";
import { escapeRegExp } from "../lib/util";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { expectRefusedStart } from "./mod-servers";

const UNSUPPORTED_MINECRAFT = "1.21.5";
const UNSUPPORTED_NEOFORGE = "21.5.101";
const UNSUPPORTED_NEOFORGE_INSTALLER_SHA256 = "a337d3d6de4b0bc5e0c38bde829078b071ddd55352395b944f4f9020a1b37974";
const UNSUPPORTED_NEOFORGE_JAVA = 21;
const REFUSED_START_LINES = ["neoforge-1.21.1"] as const;
const REFUSED_START_TIMEOUT_MS = 240_000;

const unsupportedNeoForge = new ForgeFamilyBuild({
  loader: "neoforge",
  vanilla: new VanillaTraits(UNSUPPORTED_MINECRAFT),
  loaderVersion: UNSUPPORTED_NEOFORGE,
  installer: installerArtifact("neoforge", UNSUPPORTED_NEOFORGE, UNSUPPORTED_NEOFORGE_INSTALLER_SHA256),
  java: UNSUPPORTED_NEOFORGE_JAVA,
  packetEventsMissing: null,
});

function declaredMinecraftRange(): string {
  return MOD_TARGETS.neoforge.map((target) => `[${target.minecraft},${target.minecraft}]`).join(",");
}

function wrongMinecraft(): RegExp {
  return new RegExp(
    `Mod ID: 'minecraft', Requested by: 'modl', Expected range: '${escapeRegExp(declaredMinecraftRange())}', Actual version: '${escapeRegExp(UNSUPPORTED_MINECRAFT)}'`,
  );
}

export const neoforgeUnsupportedMinecraft = defineScenario({
  name: "neoforge-unsupported-minecraft",
  description: `the NeoForge mod on Minecraft ${UNSUPPORTED_MINECRAFT}, which it has no adapter for, stops the server at mod loading: NeoForge names the Minecraft versions the mod declares, and modl never loads`,
  topologies: ["standalone"],
  coverage: COVERAGE.everywhere,
  lines: REFUSED_START_LINES,
  async run(t: ScenarioContext) {
    const serverDir = join(RUNTIME_DIR, "neoforge-unsupported-minecraft");
    await expectRefusedStart(t, {
      starting: `a NeoForge ${UNSUPPORTED_NEOFORGE} server for Minecraft ${UNSUPPORTED_MINECRAFT} starts with the modl mod`,
      refusal: "NeoForge refuses the mod for its Minecraft version, and modl never loads",
      serverDir,
      exitsWithError: false,
      expectations: [
        ["NeoForge stops at the missing dependency", /Missing or unsupported mandatory dependencies:/],
        ["NeoForge names the Minecraft versions the mod declares", wrongMinecraft()],
      ],
      start: async () => {
        await unsupportedNeoForge.prepare(t.logger);
        return unsupportedNeoForge.startOnce(serverDir, REFUSED_START_TIMEOUT_MS);
      },
    });
  },
});
