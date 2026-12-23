import { create } from '@bufbuild/protobuf';
import { queryOptions, useQuery } from '@tanstack/react-query';
import {
  ReplaySettingsSchema,
} from '@proto/modl/v1/replay_pb.ts';
import {
  ReplaySettingsEnvelopeSchema,
  UpdateReplaySettingsRequestSchema,
  type ReplaySettingsEnvelope,
} from '@proto/modl/v1/replay_panel_pb.ts';
import { protoFetch, protoSend } from '@/lib/proto-fetch';
import { toNum } from '@/lib/proto-ui';
import { useVersionedSettingsSave, type SettingsWrite } from './settings';
import { useConnectedServers } from './servers';
import type { QueryGate } from './query-gate';

const REPLAY_SETTINGS_PATH = '/v1/panel/settings/replays';

export interface ReplaySettings {
  enabled: boolean;
  recordEveryPlayer: boolean;
  recordOnAnticheatFlag: boolean;
  anticheatIntegration: boolean;
  windowSeconds: number;
  radiusBlocks: number;
  memoryBudgetMb: number;
  anticheatName: string;
}

export interface VersionedReplaySettings {
  value: ReplaySettings;
  version: number;
  choiceMade: boolean;
}

export interface ReplayServerStatus {
  key: string;
  name: string;
  replaysSupported: boolean;
  replaysActive: boolean;
  anticheatIntegrationActive: boolean;
  detectedAnticheats: readonly string[];
  memoryBudgetMb: number | null;
}

function versionedOf(envelope: ReplaySettingsEnvelope): VersionedReplaySettings | null {
  const data = envelope.data;
  if (data === undefined) return null;
  return {
    value: {
      enabled: data.enabled,
      recordEveryPlayer: data.recordEveryPlayer,
      recordOnAnticheatFlag: data.recordOnAnticheatFlag,
      anticheatIntegration: data.anticheatIntegration,
      windowSeconds: data.windowSeconds,
      radiusBlocks: data.radiusBlocks,
      memoryBudgetMb: data.memoryBudgetMb,
      anticheatName: data.anticheatName,
    },
    version: envelope.meta === undefined ? 0 : toNum(envelope.meta.version),
    choiceMade: envelope.choiceMadeAt !== undefined,
  };
}

const replaySettingsQuery = () => queryOptions({
  queryKey: [REPLAY_SETTINGS_PATH],
  queryFn: async () => versionedOf(await protoFetch(ReplaySettingsEnvelopeSchema, REPLAY_SETTINGS_PATH)),
  refetchOnWindowFocus: false,
});

export function useReplaySettings({ enabled = true }: QueryGate = {}) {
  return useQuery({ ...replaySettingsQuery(), enabled });
}

export function useSaveReplaySettings() {
  return useVersionedSettingsSave(replaySettingsQuery().queryKey, async ({ expectedVersion, value }: SettingsWrite<ReplaySettings>) => versionedOf(await protoSend(
    'PUT',
    REPLAY_SETTINGS_PATH,
    UpdateReplaySettingsRequestSchema,
    create(UpdateReplaySettingsRequestSchema, { expectedVersion: BigInt(expectedVersion), settings: create(ReplaySettingsSchema, value) }),
    ReplaySettingsEnvelopeSchema,
  )), { cached: (saved) => saved });
}

export function useReplayServerStatuses({ enabled = true }: QueryGate = {}) {
  const servers = useConnectedServers({ enabled });
  const statuses: ReplayServerStatus[] = (servers.data ?? []).flatMap((server) => {
    const features = server.features?.replays ?? null;
    if (features === null) return [];
    return [{
      key: server.instanceId || server.name,
      name: server.name,
      replaysSupported: features.replaysSupported,
      replaysActive: features.replaysActive,
      anticheatIntegrationActive: features.anticheatIntegrationActive,
      detectedAnticheats: features.detectedAnticheats,
      memoryBudgetMb: features.replayMemoryBudgetMb,
    }];
  });
  return { statuses, isPending: servers.isPending };
}
