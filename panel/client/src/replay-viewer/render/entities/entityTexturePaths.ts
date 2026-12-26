const HORSE_COLORS = ['white', 'creamy', 'chestnut', 'brown', 'black', 'gray', 'darkbrown'];
const COLOR_MASK = 255;
const DEFAULT_WOOD = 'oak';
const BOAT = /^(?:(.+?)_)??(?:chest_)?(?:boat|raft)$/;
const MINECART_TEXTURES = ['minecart', 'minecart/minecart'];

const ENTITY_TEXTURES: ReadonlyMap<string, readonly string[]> = new Map([
  ['zombie', ['zombie/zombie']],
  ['husk', ['zombie/husk']],
  ['drowned', ['zombie/drowned']],
  ['skeleton', ['skeleton/skeleton']],
  ['stray', ['skeleton/stray']],
  ['wither_skeleton', ['skeleton/wither_skeleton']],
  ['creeper', ['creeper/creeper']],
  ['spider', ['spider/spider']],
  ['cave_spider', ['spider/cave_spider']],
  ['enderman', ['enderman/enderman']],
  ['villager', ['villager/villager']],
  ['wandering_trader', ['wandering_trader/wandering_trader', 'wandering_trader']],
  ['cow', ['cow/cow_temperate', 'cow/temperate_cow', 'cow/cow']],
  ['mooshroom', ['cow/mooshroom_red', 'cow/red_mooshroom', 'cow/mooshroom']],
  ['pig', ['pig/pig_temperate', 'pig/temperate_pig', 'pig/pig']],
  ['sheep', ['sheep/sheep']],
  ['chicken', ['chicken/chicken_temperate', 'chicken/temperate_chicken', 'chicken']],
  ['donkey', ['horse/donkey']],
  ['mule', ['horse/mule']],
  ['skeleton_horse', ['horse/horse_skeleton']],
  ['zombie_horse', ['horse/horse_zombie']],
  ['armor_stand', ['armorstand/armorstand', 'armorstand/wood']],
  ['minecart', MINECART_TEXTURES],
  ['chest_minecart', MINECART_TEXTURES],
  ['furnace_minecart', MINECART_TEXTURES],
  ['hopper_minecart', MINECART_TEXTURES],
  ['tnt_minecart', MINECART_TEXTURES],
  ['command_block_minecart', MINECART_TEXTURES],
  ['spawner_minecart', MINECART_TEXTURES],
]);

export const TEXTURED_ENTITIES: readonly string[] = ['horse', 'boat', 'chest_boat', ...ENTITY_TEXTURES.keys()];

function texturePath(id: string): string {
  return `textures/entity/${id}.png`;
}

export const ENDERMAN_EYES = ['enderman/enderman_eyes'].map(texturePath);
export const VILLAGER_TYPE = ['villager/type/plains'].map(texturePath);
export const SHEEP_WOOL = ['sheep/sheep_wool', 'sheep/sheep_fur'].map(texturePath);

export function isBoat(name: string): boolean {
  return BOAT.test(name);
}

function textureIds(name: string, variant: number): readonly string[] {
  if (name === 'horse') return [`horse/horse_${HORSE_COLORS[variant & COLOR_MASK] ?? 'white'}`];
  const boat = BOAT.exec(name);
  if (boat !== null) return [`boat/${boat[1] ?? DEFAULT_WOOD}`];
  return ENTITY_TEXTURES.get(name) ?? [];
}

export function entityTextures(name: string, variant: number): readonly string[] {
  return textureIds(name, variant).map(texturePath);
}
