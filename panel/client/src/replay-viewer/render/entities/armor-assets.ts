import { bareName } from '../../format/ids.ts';

export interface ArmorAssets {
  readonly equipment: string;
  readonly legacy: string;
}

const TURTLE_SHELL: ArmorAssets = { equipment: 'turtle_scute', legacy: 'turtle' };

export function armorAssets(item: string): ArmorAssets | null {
  const name = bareName(item);
  if (name === 'turtle_helmet') return TURTLE_SHELL;
  const match = /^(leather|chainmail|iron|golden|gold|diamond|netherite|copper)_(helmet|chestplate|leggings|boots)$/.exec(name);
  if (match === null) return null;
  const material = match[1] ?? '';
  const asset = material === 'golden' ? 'gold' : material;
  return { equipment: asset, legacy: asset };
}
