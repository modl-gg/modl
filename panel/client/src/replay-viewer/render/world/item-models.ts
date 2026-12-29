import { type JsonRecord, arrayField, isRecord, recordField, stringField } from '../../assets/json.ts';
import type { ResourcePack } from '../../assets/resource-pack.ts';
import { bareName } from '../../format/ids.ts';

export type HandContext = 'thirdperson_righthand' | 'thirdperson_lefthand';
export type MeshContext = HandContext | 'ground';
export type DisplayContext = MeshContext | 'gui';

export const MESH_CONTEXTS: readonly MeshContext[] = ['thirdperson_righthand', 'thirdperson_lefthand', 'ground'];

const MAX_DEPTH = 12;

function isHand(context: DisplayContext): context is HandContext {
  return context === 'thirdperson_righthand' || context === 'thirdperson_lefthand';
}

function listsContext(when: unknown, context: DisplayContext): boolean {
  return Array.isArray(when) ? when.includes(context) : when === context;
}

function contextModel(node: JsonRecord, context: DisplayContext, depth: number): string | null {
  const match = arrayField(node, 'cases').filter(isRecord).find((entry) => listsContext(entry['when'], context));
  return firstModel(match === undefined ? node['fallback'] : match['model'], context, depth + 1);
}

function firstModel(node: unknown, context: DisplayContext, depth: number): string | null {
  if (!isRecord(node) || depth > MAX_DEPTH) return null;
  const type = bareName(stringField(node, 'type') ?? 'model');
  if (type === 'model') return stringField(node, 'model');
  if (type === 'special') return stringField(node, 'base');
  if (type === 'composite') {
    for (const child of arrayField(node, 'models')) {
      const found = firstModel(child, context, depth + 1);
      if (found !== null) return found;
    }
    return null;
  }
  if (type === 'select' && bareName(stringField(node, 'property') ?? '') === 'display_context') return contextModel(node, context, depth);
  const fallback = firstModel(node['fallback'], context, depth + 1);
  if (fallback !== null) return fallback;
  for (const key of ['on_false', 'on_true']) {
    const found = firstModel(node[key], context, depth + 1);
    if (found !== null) return found;
  }
  for (const entry of [...arrayField(node, 'cases'), ...arrayField(node, 'entries')]) {
    if (!isRecord(entry)) continue;
    const found = firstModel(entry['model'], context, depth + 1);
    if (found !== null) return found;
  }
  return null;
}

export function itemModelId(pack: ResourcePack, itemKey: string, context: DisplayContext): string | null {
  const name = bareName(itemKey);
  if (pack.hasItemDefinitions()) {
    const definition = pack.itemDefinition(name);
    if (isRecord(definition)) {
      const found = firstModel(recordField(definition, 'model'), context, 0);
      if (found !== null) return found;
    }
  }
  const names = isHand(context) ? [`item/${name}_in_hand`, `item/${name}`] : [`item/${name}`];
  return names.find((id) => pack.model(id) !== null) ?? null;
}
