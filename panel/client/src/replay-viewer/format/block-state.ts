export type BlockProperties = Readonly<Record<string, string>>;

export interface BlockState {
  readonly name: string;
  readonly properties: BlockProperties;
}

export const AIR_NAME = 'air';

const AIR_NAMES: ReadonlySet<string> = new Set([AIR_NAME, 'cave_air', 'void_air']);

export function isAirName(name: string): boolean {
  return AIR_NAMES.has(name);
}

export function propertiesKey(properties: BlockProperties): string {
  return Object.keys(properties).sort().map((key) => `${key}=${properties[key] ?? ''}`).join(',');
}

export function stateKey(state: BlockState): string {
  return `${state.name}[${propertiesKey(state.properties)}]`;
}
