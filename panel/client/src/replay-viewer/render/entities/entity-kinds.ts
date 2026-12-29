const NO_MODEL_TYPES: ReadonlySet<string> = new Set(['interaction', 'marker', 'block_display', 'item_display', 'text_display']);
const NAMED_WHILE_INVISIBLE: ReadonlySet<string> = new Set(['armor_stand', ...NO_MODEL_TYPES]);
const DEFAULT_SHADOW_RADIUS = 0.5;

const SHADOW_RADIUS: ReadonlyMap<string, number> = new Map([
  ['player', 0.5], ['zombie', 0.5], ['husk', 0.5], ['drowned', 0.5], ['skeleton', 0.5], ['stray', 0.5], ['wither_skeleton', 0.7], ['creeper', 0.5], ['spider', 1], ['cave_spider', 0.7],
  ['enderman', 0.5], ['villager', 0.5], ['wandering_trader', 0.5], ['cow', 0.7], ['mooshroom', 0.7], ['pig', 0.7], ['sheep', 0.7], ['chicken', 0.3], ['horse', 0.75], ['donkey', 0.75],
  ['mule', 0.75], ['armor_stand', 0], ['item', 0.15], ['falling_block', 0.5], ['tnt', 0.5],
]);

export function hasNoModel(type: string): boolean {
  return NO_MODEL_TYPES.has(type);
}

export function showsNameWhileInvisible(type: string): boolean {
  return NAMED_WHILE_INVISIBLE.has(type);
}

export function shadowRadius(type: string): number {
  if (hasNoModel(type)) return 0;
  return SHADOW_RADIUS.get(type) ?? DEFAULT_SHADOW_RADIUS;
}
