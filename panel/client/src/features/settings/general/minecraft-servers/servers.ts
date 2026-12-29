import { useQuery } from '@tanstack/react-query';
import { ServerRole } from '@proto/modl/v1/common_pb.ts';
import {
  type ServerFeatureStatus,
} from '@proto/modl/v1/servers_pb.ts';
import {
  ConnectedServersResponseSchema,
  ServerCompatibility,
  type ConnectedServer as ConnectedServerMessage,
} from '@proto/modl/v1/servers_panel_pb.ts';
import { VoicePluginKind, type VoicePlugin as VoicePluginMessage } from '@proto/modl/v1/voice_pb.ts';
import { protoFetch } from '@/api/proto-fetch';
import { tsToIso } from '@/api/proto-ui';
import type { QueryGate } from '@/api/query-gate';

const CONNECTED_SERVERS_PATH = '/v1/panel/servers/connected';
const CONNECTED_SERVERS_REFRESH_MS = 3_000;

export type ConnectedServerRole = 'core' | 'member' | 'refused';

export type ServerVersionCompatibility = 'compatible' | 'plugin-older' | 'server-older' | 'unknown';

export interface ConnectedServer {
  instanceId: string;
  name: string;
  platform: string;
  pluginVersion: string;
  serverVersion: string;
  onlinePlayers: number;
  lastSeen: string | null;
  role: ConnectedServerRole;
  keyName: string | null;
  hubConnected: boolean;
  compatibility: ServerVersionCompatibility;
  features: ServerFeatures | null;
}

export interface ServerFeatures {
  replays: ServerReplayFeatures | null;
  voicePlugins: readonly VoicePlugin[];
}

export interface ServerReplayFeatures {
  replaysSupported: boolean;
  replaysActive: boolean;
  anticheatIntegrationActive: boolean;
  detectedAnticheats: readonly string[];
  replayMemoryBudgetMb: number | null;
}

export type VoicePluginName = 'simple-voice-chat' | 'plasmo-voice';

export interface VoicePlugin {
  name: VoicePluginName;
  version: string;
}

function toVoicePluginName(kind: VoicePluginKind): VoicePluginName | null {
  switch (kind) {
    case VoicePluginKind.SIMPLE_VOICE_CHAT:
      return 'simple-voice-chat';
    case VoicePluginKind.PLASMO_VOICE:
      return 'plasmo-voice';
    case VoicePluginKind.UNSPECIFIED:
      return null;
  }
}

function toVoicePlugins(plugins: readonly VoicePluginMessage[]): VoicePlugin[] {
  return plugins.flatMap((plugin) => {
    const name = toVoicePluginName(plugin.kind);
    return name === null ? [] : [{ name, version: plugin.version }];
  });
}

function toReplayFeatures(features: ServerFeatureStatus): ServerReplayFeatures | null {
  if (features.serverFeaturesAbsent) return null;
  return {
    replaysSupported: features.replaysSupported,
    replaysActive: features.replaysActive,
    anticheatIntegrationActive: features.anticheatIntegrationActive,
    detectedAnticheats: features.detectedAnticheats,
    replayMemoryBudgetMb: features.replayMemoryBudgetMb === 0 ? null : features.replayMemoryBudgetMb,
  };
}

function toFeatures(features: ServerFeatureStatus | undefined): ServerFeatures | null {
  if (features === undefined) return null;
  return {
    replays: toReplayFeatures(features),
    voicePlugins: toVoicePlugins(features.voice?.detectedVoicePlugins ?? []),
  };
}

function toRole(role: ServerRole): ConnectedServerRole {
  switch (role) {
    case ServerRole.MEMBER:
      return 'member';
    case ServerRole.CORE:
      return 'core';
    case ServerRole.UNSPECIFIED:
      return 'refused';
  }
}

function toCompatibility(compatibility: ServerCompatibility): ServerVersionCompatibility {
  switch (compatibility) {
    case ServerCompatibility.COMPATIBLE:
      return 'compatible';
    case ServerCompatibility.PLUGIN_OLDER:
      return 'plugin-older';
    case ServerCompatibility.SERVER_OLDER:
      return 'server-older';
    case ServerCompatibility.UNKNOWN:
    case ServerCompatibility.UNSPECIFIED:
      return 'unknown';
  }
}

function toConnectedServer(server: ConnectedServerMessage): ConnectedServer {
  return {
    instanceId: server.instanceId,
    name: server.name,
    platform: server.platform,
    pluginVersion: server.pluginVersion,
    serverVersion: server.serverVersion,
    onlinePlayers: server.onlinePlayers,
    lastSeen: tsToIso(server.lastSeen),
    role: toRole(server.role),
    keyName: server.keyName ?? null,
    hubConnected: server.hubConnected,
    compatibility: toCompatibility(server.compatibility),
    features: toFeatures(server.features),
  };
}

export function useConnectedServers({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [CONNECTED_SERVERS_PATH],
    enabled,
    queryFn: async () => (await protoFetch(ConnectedServersResponseSchema, CONNECTED_SERVERS_PATH)).servers.map(toConnectedServer),
    refetchInterval: CONNECTED_SERVERS_REFRESH_MS,
    refetchIntervalInBackground: false,
    retry: false,
  });
}
