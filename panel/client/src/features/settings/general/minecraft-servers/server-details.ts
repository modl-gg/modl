import type { TFunction } from 'i18next';
import type { ConnectedServer, ServerVersionCompatibility, VoicePlugin, VoicePluginName } from '@/features/settings/general/minecraft-servers/servers';
import type { ServerKeyRole } from '@/features/settings/general/minecraft-servers/server-keys';
import type { ServerRow } from '@/features/settings/general/minecraft-servers/server-rows';
import { platformLabel } from '@/features/update/platform-labels';

export const KEY_ROLE_KEYS: Record<ServerKeyRole, string> = {
  'behind-proxy': 'settings.servers.roleBehindProxy',
  core: 'settings.servers.roleCore',
};

const COMPATIBILITY_KEYS: Record<ServerVersionCompatibility, string | null> = {
  compatible: null,
  'plugin-older': 'settings.servers.compatibilityPluginOlder',
  'server-older': 'settings.servers.compatibilityServerOlder',
  unknown: null,
};

const VOICE_PLUGIN_KEYS: Record<VoicePluginName, string> = {
  'simple-voice-chat': 'settings.servers.voicePlugin.simpleVoiceChat',
  'plasmo-voice': 'settings.servers.voicePlugin.plasmoVoice',
};

function compatibilityKey(connection: ConnectedServer): string | null {
  if (connection.role === 'refused' && connection.compatibility === 'unknown') return 'settings.servers.compatibilityUnknown';
  return COMPATIBILITY_KEYS[connection.compatibility];
}

export function serverRowName(row: ServerRow, t: TFunction): string {
  const name = row.serverKey?.name ?? row.proxied?.name ?? row.connections[0]?.name ?? '';
  return name === '' ? t('settings.servers.unnamed') : name;
}

export function connectionProblems(connection: ConnectedServer): string[] {
  const compatibility = compatibilityKey(connection);
  return [
    ...(connection.role === 'refused' ? ['settings.servers.refused'] : []),
    ...(compatibility === null ? [] : [compatibility]),
  ];
}

export function connectionSummary(connection: ConnectedServer, t: TFunction): string {
  return [
    connection.platform === '' ? '' : platformLabel(connection.platform, t),
    connection.serverVersion,
    t('settings.servers.playersOnline', { number: connection.onlinePlayers }),
  ].filter((part) => part !== '').join(', ');
}

export function voicePluginLabel(plugin: VoicePlugin, t: TFunction): string {
  const name = t(VOICE_PLUGIN_KEYS[plugin.name]);
  return plugin.version === '' ? name : t('settings.servers.voicePluginVersion', { name, version: plugin.version });
}
