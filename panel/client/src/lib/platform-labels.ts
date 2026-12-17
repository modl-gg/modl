import type { TFunction } from 'i18next';

const PLATFORM_LABEL_KEYS: ReadonlyMap<string, string> = new Map([
  ['SPIGOT', 'settings.servers.platformPaper'],
  ['VELOCITY', 'settings.servers.platformVelocity'],
  ['BUNGEECORD', 'settings.servers.platformBungee'],
  ['FABRIC', 'settings.servers.platformFabric'],
  ['NEOFORGE', 'settings.servers.platformNeoForge'],
  ['FORGE', 'settings.servers.platformForge'],
]);

export function platformLabelKey(platform: string): string | undefined {
  return PLATFORM_LABEL_KEYS.get(platform.toUpperCase());
}

export function platformLabel(platform: string, t: TFunction): string {
  const key = platformLabelKey(platform);
  return key === undefined ? platform : t(key);
}
