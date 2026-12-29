import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  ServerUpdateProblem as ProblemMessage,
  ServerUpdateStatus as StageMessage,
  type ServerUpdateReport as ReportMessage,
} from '@proto/modl/v1/servers_pb.ts';
import {
  DeploymentKind,
  DismissUpdateRequestSchema,
  InstallAvailability,
  InstallFailure,
  InstallPhase,
  InstallUpdateRequestSchema,
  ServerRolloutPhase,
  UpdateCheckOutcome,
  UpdateSettingsRequestSchema,
  UpdateStatusResponseSchema,
  type AvailableRelease,
  type ServerRollout as RolloutMessage,
  type ServerUpdate as ServerMessage,
  type UpdateStatusResponse,
} from '@proto/modl/v1/updates_pb.ts';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { tsToIso } from '@/api/proto-ui';
import {
  isServerDownloading,
  type ServerRollout,
  type ServerUpdate,
  type ServerUpdateProblem,
  type ServerUpdateReport,
  type ServerUpdateStage,
} from '@/features/update/server-updates';
import { canCheckNow } from '@/features/update/update-checks';
import type { InstructionAvailability } from '@/features/update/update-instructions';
import type { QueryGate } from '@/api/query-gate';

const UPDATES_PATH = '/v1/panel/updates';
const IDLE_REFRESH_MS = 5 * 60 * 1000;
const INSTALLING_REFRESH_MS = 2_000;
const ROLLOUT_REFRESH_MS = 15_000;

export type UpdateDeployment = 'jar' | 'embedded' | 'docker' | 'unmanaged';
export type UpdateAvailability = InstructionAvailability;
export type UpdateInstallStage = 'idle' | 'downloading' | 'preparing' | 'restarting' | 'failed';
export type UpdateInstallProblem =
  | 'download'
  | 'verification'
  | 'diskSpace'
  | 'backupDirectory'
  | 'database'
  | 'preparation'
  | 'internal';
export type UpdateCheckResult =
  | 'succeeded'
  | 'noRelease'
  | 'networkError'
  | 'rateLimited'
  | 'invalidSignature'
  | 'invalidManifest'
  | 'unsupportedFormat';

export interface AvailableUpdate {
  version: string;
  prerelease: boolean;
  critical: boolean;
  publishedAt: string | null;
  releaseUrl: string;
  availability: UpdateAvailability;
  imageReference: string;
  minUpgradeFrom: string;
  minJava: number;
  requiredVersion: string | null;
}

export interface UpdateStatus {
  currentVersion: string;
  deployment: UpdateDeployment;
  release: AvailableUpdate | null;
  dismissed: boolean;
  checksEnabled: boolean;
  checksManagedByConfig: boolean;
  canCheckNow: boolean;
  includePrereleases: boolean;
  automaticPatches: boolean;
  automaticPatchesSupported: boolean;
  lastCheckedAt: string | null;
  nextCheckAt: string | null;
  lastOutcome: UpdateCheckResult | null;
  install: {
    stage: UpdateInstallStage;
    targetVersion: string | null;
    problem: UpdateInstallProblem | null;
    downloadPercent: number;
  };
  lastFailure: { fromVersion: string; toVersion: string; failedAt: string | null; databaseRestored: boolean } | null;
  incompatibleServers: number;
  preUpdateBackup: boolean;
  servers: ServerUpdate[];
  rollout: ServerRollout | null;
}

export interface UpdatePreferences {
  checksEnabled: boolean;
  includePrereleases: boolean;
  automaticPatches: boolean;
}

const SERVER_STAGES: ReadonlyMap<StageMessage, ServerUpdateStage> = new Map([
  [StageMessage.CURRENT, 'current'],
  [StageMessage.DOWNLOADING, 'downloading'],
  [StageMessage.READY, 'ready'],
  [StageMessage.RESTART, 'restart'],
  [StageMessage.BLOCKED, 'blocked'],
  [StageMessage.FAILED, 'failed'],
]);

const SERVER_PROBLEMS: ReadonlyMap<ProblemMessage, ServerUpdateProblem> = new Map([
  [ProblemMessage.TURNED_OFF, 'turnedOff'],
  [ProblemMessage.UNSIGNED_BUILD, 'unsignedBuild'],
  [ProblemMessage.DOWNLOAD_FAILED, 'downloadFailed'],
  [ProblemMessage.RELEASE_REJECTED, 'releaseRejected'],
  [ProblemMessage.UPGRADE_PATH, 'upgradePath'],
  [ProblemMessage.REQUIREMENT_UNMET, 'requirementUnmet'],
  [ProblemMessage.REQUIREMENT_UNKNOWN, 'requirementUnknown'],
  [ProblemMessage.SERVER_UNSUPPORTED, 'serverUnsupported'],
  [ProblemMessage.DISK_FULL, 'diskFull'],
  [ProblemMessage.NOT_WRITABLE, 'notWritable'],
  [ProblemMessage.JAR_NOT_FOUND, 'jarNotFound'],
  [ProblemMessage.JAR_CHANGED, 'jarChanged'],
  [ProblemMessage.JAR_LINKED, 'jarLinked'],
  [ProblemMessage.JAR_DUPLICATED, 'jarDuplicated'],
  [ProblemMessage.JAR_LOCKED, 'jarLocked'],
  [ProblemMessage.UPDATE_FOLDER_OFF, 'updateFolderOff'],
  [ProblemMessage.JAR_PUT_BACK, 'jarPutBack'],
  [ProblemMessage.START_FAILED, 'startFailed'],
  [ProblemMessage.WITHDRAWN, 'withdrawn'],
]);

function deployment(kind: DeploymentKind): UpdateDeployment {
  switch (kind) {
    case DeploymentKind.JAR:
      return 'jar';
    case DeploymentKind.EMBEDDED:
      return 'embedded';
    case DeploymentKind.DOCKER:
      return 'docker';
    case DeploymentKind.UNMANAGED:
    case DeploymentKind.UNSPECIFIED:
      return 'unmanaged';
  }
}

function availability(value: InstallAvailability): UpdateAvailability {
  switch (value) {
    case InstallAvailability.AVAILABLE:
      return 'available';
    case InstallAvailability.DOCKER:
      return 'docker';
    case InstallAvailability.WITH_SERVERS:
      return 'withServers';
    case InstallAvailability.UPGRADE_PATH_UNSUPPORTED:
      return 'upgradePath';
    case InstallAvailability.JAVA_TOO_OLD:
      return 'java';
    case InstallAvailability.LAUNCHER_TOO_OLD:
      return 'launcher';
    case InstallAvailability.HOST_TOO_OLD:
      return 'hostTooOld';
    case InstallAvailability.ARTIFACT_MISSING:
      return 'artifactMissing';
    case InstallAvailability.SIGNING_KEY_UNKNOWN_TO_HOST:
      return 'signingKey';
    case InstallAvailability.REQUIREMENT_UNKNOWN:
    case InstallAvailability.PLUGIN_JAR_REQUIRED:
      return 'requirement';
    case InstallAvailability.UNMANAGED:
    case InstallAvailability.UNSPECIFIED:
      return 'unmanaged';
  }
}

function stage(phase: InstallPhase): UpdateInstallStage {
  switch (phase) {
    case InstallPhase.DOWNLOADING:
      return 'downloading';
    case InstallPhase.PREPARING:
      return 'preparing';
    case InstallPhase.RESTARTING:
      return 'restarting';
    case InstallPhase.FAILED:
      return 'failed';
    case InstallPhase.IDLE:
    case InstallPhase.UNSPECIFIED:
      return 'idle';
  }
}

function problem(failure: InstallFailure): UpdateInstallProblem | null {
  switch (failure) {
    case InstallFailure.DOWNLOAD:
      return 'download';
    case InstallFailure.VERIFICATION:
      return 'verification';
    case InstallFailure.DISK_SPACE:
      return 'diskSpace';
    case InstallFailure.BACKUP_DIRECTORY:
      return 'backupDirectory';
    case InstallFailure.DATABASE:
      return 'database';
    case InstallFailure.PREPARATION:
      return 'preparation';
    case InstallFailure.INTERNAL:
      return 'internal';
    case InstallFailure.UNSPECIFIED:
      return null;
  }
}

function outcome(value: UpdateCheckOutcome): UpdateCheckResult | null {
  switch (value) {
    case UpdateCheckOutcome.SUCCEEDED:
      return 'succeeded';
    case UpdateCheckOutcome.NO_RELEASE:
      return 'noRelease';
    case UpdateCheckOutcome.NETWORK_ERROR:
      return 'networkError';
    case UpdateCheckOutcome.RATE_LIMITED:
      return 'rateLimited';
    case UpdateCheckOutcome.INVALID_SIGNATURE:
      return 'invalidSignature';
    case UpdateCheckOutcome.INVALID_MANIFEST:
      return 'invalidManifest';
    case UpdateCheckOutcome.UNSUPPORTED_FORMAT:
      return 'unsupportedFormat';
    case UpdateCheckOutcome.UNSPECIFIED:
      return null;
  }
}

function toRelease(release: AvailableRelease): AvailableUpdate {
  return {
    version: release.version,
    prerelease: release.prerelease,
    critical: release.critical,
    publishedAt: tsToIso(release.publishedAt),
    releaseUrl: release.releaseUrl,
    availability: availability(release.installAvailability),
    imageReference: release.imageReference,
    minUpgradeFrom: release.minUpgradeFrom,
    minJava: release.minJava,
    requiredVersion: release.requiredVersion ?? null,
  };
}

function toReport({ status, version, problem: reported, requirement }: ReportMessage, requirementLabel: string): ServerUpdateReport {
  return {
    stage: SERVER_STAGES.get(status) ?? 'unknown',
    version,
    problem: SERVER_PROBLEMS.get(reported ?? ProblemMessage.UNSPECIFIED) ?? 'other',
    requirement: requirement === undefined
      ? null
      : { name: requirementLabel, needed: requirement.needed, installed: requirement.installed ?? null },
  };
}

function toServer({ id, name, platform, pluginVersion, connected, update, requirementLabel }: ServerMessage): ServerUpdate {
  return { id, name, platform, pluginVersion, connected, report: update === undefined ? null : toReport(update, requirementLabel) };
}

function toRollout({ version, phase, panelReady, continued }: RolloutMessage): ServerRollout {
  return { version, phase: phase === ServerRolloutPhase.RESTARTING ? 'restarting' : 'preparing', panelReady, continued };
}

export function toUpdateStatus(response: UpdateStatusResponse): UpdateStatus {
  return {
    currentVersion: response.currentVersion,
    deployment: deployment(response.deployment),
    release: response.release ? toRelease(response.release) : null,
    dismissed: response.dismissed,
    checksEnabled: response.settings?.checksEnabled ?? false,
    checksManagedByConfig: response.settings?.checksManagedByConfig ?? false,
    canCheckNow: response.settings !== undefined && canCheckNow(response.settings),
    includePrereleases: response.settings?.includePrereleases ?? false,
    automaticPatches: response.settings?.automaticPatches ?? false,
    automaticPatchesSupported: response.settings?.automaticPatchesSupported ?? false,
    lastCheckedAt: tsToIso(response.lastCheckedAt),
    nextCheckAt: tsToIso(response.nextCheckAt),
    lastOutcome: outcome(response.lastOutcome),
    install: {
      stage: stage(response.install?.phase ?? InstallPhase.UNSPECIFIED),
      targetVersion: response.install?.targetVersion ?? null,
      problem: problem(response.install?.failure ?? InstallFailure.UNSPECIFIED),
      downloadPercent: response.install?.downloadPercent ?? 0,
    },
    lastFailure: response.lastFailure
      ? {
          fromVersion: response.lastFailure.fromVersion,
          toVersion: response.lastFailure.toVersion,
          failedAt: tsToIso(response.lastFailure.failedAt),
          databaseRestored: response.lastFailure.databaseRestored,
        }
      : null,
    incompatibleServers: response.incompatibleServers,
    preUpdateBackup: response.preUpdateBackup,
    servers: response.servers.map(toServer),
    rollout: response.rollout === undefined ? null : toRollout(response.rollout),
  };
}

export function isInstalling(status: UpdateStatus | undefined): boolean {
  const current = status?.install.stage;
  return current === 'downloading' || current === 'preparing' || current === 'restarting';
}

export function updateRefreshInterval(status: UpdateStatus | undefined): number {
  if (status === undefined) return IDLE_REFRESH_MS;
  if (isInstalling(status) || isServerDownloading(status.servers)) return INSTALLING_REFRESH_MS;
  return status.rollout === null ? IDLE_REFRESH_MS : ROLLOUT_REFRESH_MS;
}

export function useUpdateStatus({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: [UPDATES_PATH],
    enabled,
    queryFn: async () => toUpdateStatus(await protoFetch(UpdateStatusResponseSchema, UPDATES_PATH)),
    refetchInterval: (query) => updateRefreshInterval(query.state.data),
    refetchIntervalInBackground: false,
    retry: false,
  });
}

function useUpdatesMutation<T>(send: (input: T) => Promise<UpdateStatusResponse>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: T) => toUpdateStatus(await send(input)),
    onSuccess: (status) => {
      queryClient.setQueryData([UPDATES_PATH], status);
    },
  });
}

function useUpdatesAction(action: string) {
  return useUpdatesMutation(async () =>
    protoFetch(UpdateStatusResponseSchema, `${UPDATES_PATH}/${action}`, { method: 'POST' }),
  );
}

export function useCheckForUpdates() {
  return useUpdatesAction('check');
}

export function useCancelRollout() {
  return useUpdatesAction('rollout/cancel');
}

export function useContinueRollout() {
  return useUpdatesAction('rollout/continue');
}

export function useRetryServerUpdates() {
  return useUpdatesAction('rollout/retry');
}

export function useDismissUpdate() {
  return useUpdatesMutation(async (version: string) =>
    protoSend('POST', `${UPDATES_PATH}/dismiss`, DismissUpdateRequestSchema, create(DismissUpdateRequestSchema, { version }),
      UpdateStatusResponseSchema),
  );
}

export function useSaveUpdateSettings() {
  return useUpdatesMutation(async (settings: UpdatePreferences) =>
    protoSend('PUT', `${UPDATES_PATH}/settings`, UpdateSettingsRequestSchema, create(UpdateSettingsRequestSchema, settings),
      UpdateStatusResponseSchema),
  );
}

export function useInstallUpdate() {
  return useUpdatesMutation(async (request: { version: string }) =>
    protoSend('POST', `${UPDATES_PATH}/install`, InstallUpdateRequestSchema, create(InstallUpdateRequestSchema, request),
      UpdateStatusResponseSchema),
  );
}
