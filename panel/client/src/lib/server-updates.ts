export type ServerUpdateStage = 'current' | 'downloading' | 'ready' | 'restart' | 'blocked' | 'failed' | 'unknown';

export type ServerUpdateProblem =
  | 'turnedOff'
  | 'unsignedBuild'
  | 'downloadFailed'
  | 'releaseRejected'
  | 'upgradePath'
  | 'requirementUnmet'
  | 'requirementUnknown'
  | 'serverUnsupported'
  | 'diskFull'
  | 'notWritable'
  | 'jarNotFound'
  | 'jarChanged'
  | 'jarLinked'
  | 'jarDuplicated'
  | 'jarLocked'
  | 'updateFolderOff'
  | 'jarPutBack'
  | 'startFailed'
  | 'withdrawn'
  | 'other';

export interface UnmetRequirement {
  name: string;
  needed: string;
  installed: string | null;
}

export interface ServerUpdateReport {
  stage: ServerUpdateStage;
  version: string;
  problem: ServerUpdateProblem;
  requirement: UnmetRequirement | null;
}

export interface ServerUpdate {
  name: string;
  platform: string;
  pluginVersion: string;
  connected: boolean;
  report: ServerUpdateReport | null;
}

export interface ServerRollout {
  version: string;
  phase: 'preparing' | 'restarting';
  panelReady: boolean;
  continued: boolean;
}

export interface ServersFollowingPanel {
  currentVersion: string;
  servers: readonly ServerUpdate[];
  rollout: ServerRollout | null;
}

export type ServerCondition =
  | 'updated'
  | 'waiting'
  | 'otherVersion'
  | 'downloading'
  | 'ready'
  | 'restart'
  | 'disconnected'
  | 'unknown'
  | 'problem';

export interface ServerUpdateText {
  key: string;
  values: Record<string, string>;
}

const CANNOT_GET_READY: ReadonlySet<ServerCondition> = new Set(['problem', 'disconnected', 'unknown']);
const NEWER_THAN = '>';

const REQUIREMENT_NAMES: ReadonlyMap<string, string> = new Map([
  ['java', 'Java'],
  ['packetevents', 'PacketEvents'],
  ['minecraft', 'Minecraft'],
  ['fabricloader', 'Fabric Loader'],
  ['fabric-api', 'Fabric API'],
  ['neoforge', 'NeoForge'],
  ['forge', 'Forge'],
]);

export function serverCondition(server: ServerUpdate, { currentVersion, rollout }: ServersFollowingPanel): ServerCondition {
  const stage = server.report?.stage ?? null;
  if (stage === 'blocked' || stage === 'failed') return 'problem';
  if (server.pluginVersion === (rollout?.version ?? currentVersion) && (stage === null || stage === 'current')) return 'updated';
  if (!server.connected) return 'disconnected';
  if (stage !== null && stage !== 'current') return stage;
  if (rollout === null) return 'otherVersion';
  return stage === null ? 'unknown' : 'waiting';
}

function isBehindOrReporting(server: ServerUpdate, currentVersion: string): boolean {
  const runsAnotherVersion = server.pluginVersion !== '' && server.pluginVersion !== currentVersion;
  return runsAnotherVersion || (server.report !== null && server.report.stage !== 'current');
}

export function listedServers({ currentVersion, servers, rollout }: ServersFollowingPanel): readonly ServerUpdate[] {
  return rollout === null ? servers.filter((server) => isBehindOrReporting(server, currentVersion)) : servers;
}

export function serversToUpdate(servers: readonly ServerUpdate[], release: string): ServerUpdate[] {
  return servers.filter((server) => server.pluginVersion !== '' && server.pluginVersion !== release);
}

export function rolloutIsHeldBack(following: ServersFollowingPanel): boolean {
  const { rollout, servers } = following;
  if (rollout === null || rollout.continued) return false;
  return servers.some((server) => {
    const condition = serverCondition(server, following);
    return rollout.phase === 'preparing' ? CANNOT_GET_READY.has(condition) : condition === 'problem';
  });
}

function isPrepared(server: ServerUpdate, following: ServersFollowingPanel): boolean {
  const condition = serverCondition(server, following);
  return condition === 'updated'
    || ((condition === 'ready' || condition === 'restart') && server.report?.version === following.rollout?.version);
}

export function serversLeftBehind(following: ServersFollowingPanel): ServerUpdate[] {
  return following.servers.filter((server) => !isPrepared(server, following));
}

export function serversAheadOfPanel({ servers, rollout }: ServersFollowingPanel): ServerUpdate[] {
  return rollout === null ? [] : servers.filter((server) => server.pluginVersion === rollout.version);
}

export function canRetryServers(following: ServersFollowingPanel): boolean {
  return following.servers.some((server) => serverCondition(server, following) === 'problem');
}

export function isServerDownloading(servers: readonly ServerUpdate[]): boolean {
  return servers.some((server) => server.connected && server.report?.stage === 'downloading');
}

function requirementText({ name, needed, installed }: UnmetRequirement): ServerUpdateText {
  const requirement = REQUIREMENT_NAMES.get(name) ?? name;
  if (installed === null) {
    return { key: 'settings.updates.requirement.missing', values: { name: requirement, needed } };
  }
  return needed.startsWith(NEWER_THAN)
    ? { key: 'settings.updates.requirement.newer', values: { name: requirement, needed: needed.slice(NEWER_THAN.length), installed } }
    : { key: 'settings.updates.requirement.older', values: { name: requirement, needed, installed } };
}

function problemText(report: ServerUpdateReport | null): ServerUpdateText {
  const problem = report?.problem ?? 'other';
  if (problem !== 'requirementUnmet') return { key: `settings.updates.problem.${problem}`, values: { version: report?.version ?? '' } };
  const requirement = report?.requirement ?? null;
  return requirement === null ? { key: 'settings.updates.problem.other', values: {} } : requirementText(requirement);
}

export function serverUpdateText(server: ServerUpdate, condition: ServerCondition): ServerUpdateText {
  return condition === 'problem'
    ? problemText(server.report)
    : { key: `settings.updates.server.${condition}`, values: {} };
}
