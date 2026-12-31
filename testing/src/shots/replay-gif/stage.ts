import { readdirSync, rmSync } from "node:fs";
import { join } from "node:path";
import type { Environment } from "../../lib/environment/environment";
import { patchYamlFile, writeProperties } from "../../lib/server/config-files";
import { recordEveryPlayer } from "../../video/scripts/stage";

const NATURAL_WORLD = {
  "level-type": "minecraft\\:normal",
  "generator-settings": "{}",
  "level-seed": "modl",
  "view-distance": "8",
  difficulty: "easy",
};
const RULES = [
  "gamerule spawn_mobs false",
  "gamerule show_advancement_messages false",
  "forceload add 20 -35 55 0",
  "fill 21 64 -34 54 65 -1 minecraft:air replace minecraft:tall_grass",
];
const WORLD_FOLDER = /^world(_nether|_the_end)?$/;

function prepareFiles(serverDir: string): void {
  writeProperties(join(serverDir, "server.properties"), NATURAL_WORLD);
  patchYamlFile(join(serverDir, "spigot.yml"), { "settings.bungeecord": true });
  for (const entry of readdirSync(serverDir)) if (WORLD_FOLDER.test(entry)) rmSync(join(serverDir, entry), { recursive: true, force: true });
}

export async function prepareStage(environment: Environment, server: string): Promise<void> {
  await environment.stopGracefully(server);
  prepareFiles(environment.server(server).dataDir);
  const since = await environment.log(server).mark();
  await environment.startExisting(server);
  await environment.waitReady(server, since);
  await environment.prepareWorlds();
  await recordEveryPlayer(environment, server);
  for (const rule of RULES) await environment.console(server).run(rule);
}
