export const MAX_BLOCK_ENTITIES = 65_536;
export const MAX_BLOCK_STATES = 131_072;
export const MAX_COMPACT_STATE = 0xffff;
export const MAX_COMPRESSED_BYTES = 10 * 1024 * 1024;
export const MAX_DIMENSION_HEIGHT = 4_096;
export const MAX_EVENTS = 2_000_000;
export const MAX_FRAME_BYTES = 4 * 1024 * 1024;
export const MAX_KEYFRAMES = 4_096;
export const MAX_SECTIONS = 65_536;
export const MAX_SECTION_XZ = 2 ** 21 - 1;
export const MAX_SECTION_Y = 2 ** 8 - 1;
export const MAX_SNAPSHOT_ENTRIES = 1_000_000;
export const MAX_STRINGS = 131_072;
export const MAX_UNCOMPRESSED_BYTES = 256 * 1024 * 1024;
export const MAX_WORLD_BYTES = 256 * 1024 * 1024;
export const SECTION_BLOCKS_PER_AXIS = 16;
export const SECTION_BLOCK_X_STRIDE = 1;
export const SECTION_BLOCK_Z_STRIDE = SECTION_BLOCKS_PER_AXIS;
export const SECTION_BLOCK_Y_STRIDE = SECTION_BLOCKS_PER_AXIS * SECTION_BLOCKS_PER_AXIS;
export const SECTION_STATES = SECTION_BLOCK_Y_STRIDE * SECTION_BLOCKS_PER_AXIS;
export const SECTION_LIGHT_BYTES = SECTION_STATES / 2;
export const BIOME_CELLS_PER_AXIS = 4;
export const BIOME_CELL_X_STRIDE = 1;
export const BIOME_CELL_Z_STRIDE = BIOME_CELLS_PER_AXIS;
export const BIOME_CELL_Y_STRIDE = BIOME_CELLS_PER_AXIS * BIOME_CELLS_PER_AXIS;
export const BIOME_CELLS = BIOME_CELL_Y_STRIDE * BIOME_CELLS_PER_AXIS;

export const REPLAY_LIMITS: ReadonlyMap<string, number> = new Map([
  ['biome-cell-x-stride', BIOME_CELL_X_STRIDE],
  ['biome-cell-y-stride', BIOME_CELL_Y_STRIDE],
  ['biome-cell-z-stride', BIOME_CELL_Z_STRIDE],
  ['biome-cells', BIOME_CELLS],
  ['biome-cells-per-axis', BIOME_CELLS_PER_AXIS],
  ['max-block-entities', MAX_BLOCK_ENTITIES],
  ['max-block-states', MAX_BLOCK_STATES],
  ['max-compact-state', MAX_COMPACT_STATE],
  ['max-compressed-bytes', MAX_COMPRESSED_BYTES],
  ['max-dimension-height', MAX_DIMENSION_HEIGHT],
  ['max-events', MAX_EVENTS],
  ['max-frame-bytes', MAX_FRAME_BYTES],
  ['max-keyframes', MAX_KEYFRAMES],
  ['max-section-xz', MAX_SECTION_XZ],
  ['max-section-y', MAX_SECTION_Y],
  ['max-sections', MAX_SECTIONS],
  ['max-snapshot-entries', MAX_SNAPSHOT_ENTRIES],
  ['max-strings', MAX_STRINGS],
  ['max-uncompressed-bytes', MAX_UNCOMPRESSED_BYTES],
  ['max-world-bytes', MAX_WORLD_BYTES],
  ['section-block-x-stride', SECTION_BLOCK_X_STRIDE],
  ['section-block-y-stride', SECTION_BLOCK_Y_STRIDE],
  ['section-block-z-stride', SECTION_BLOCK_Z_STRIDE],
  ['section-blocks-per-axis', SECTION_BLOCKS_PER_AXIS],
  ['section-light-bytes', SECTION_LIGHT_BYTES],
  ['section-states', SECTION_STATES],
]);
