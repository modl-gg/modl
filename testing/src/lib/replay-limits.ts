import { readFileSync } from "node:fs";
import { join } from "node:path";
import { REPO_ROOT } from "./paths";

const REPLAY_LIMITS_FILE = join(REPO_ROOT, "libs", "replay-format", "src", "test", "resources", "gg", "modl", "minecraft", "replay", "format", "replay-limits.txt");
const LINE = /^([a-z-]+) (\d+)$/;

function readReplayLimits(): ReadonlyMap<string, number> {
  const limits = new Map<string, number>();
  for (const line of readFileSync(REPLAY_LIMITS_FILE, "utf8").split("\n")) {
    if (line === "") continue;
    const match = LINE.exec(line);
    if (match?.[1] === undefined || match[2] === undefined) throw new Error(`${REPLAY_LIMITS_FILE} has a malformed line: ${line}`);
    limits.set(match[1], Number(match[2]));
  }
  return limits;
}

const LIMITS = readReplayLimits();

function limit(name: string): number {
  const value = LIMITS.get(name);
  if (value === undefined) throw new Error(`${REPLAY_LIMITS_FILE} has no ${name}`);
  return value;
}

export const SECTION_STATES = limit("section-states");
export const SECTION_BLOCK_X_STRIDE = limit("section-block-x-stride");
export const SECTION_BLOCK_Y_STRIDE = limit("section-block-y-stride");
export const SECTION_BLOCK_Z_STRIDE = limit("section-block-z-stride");
export const SECTION_BLOCKS_PER_AXIS = limit("section-blocks-per-axis");
export const BIOME_CELLS_PER_AXIS = limit("biome-cells-per-axis");
export const BIOME_CELL_X_STRIDE = limit("biome-cell-x-stride");
export const BIOME_CELL_Y_STRIDE = limit("biome-cell-y-stride");
export const BIOME_CELL_Z_STRIDE = limit("biome-cell-z-stride");
