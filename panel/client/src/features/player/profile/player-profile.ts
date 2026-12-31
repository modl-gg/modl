import type { PlayerDetail } from '@/features/player/players';
import type { EvidenceEntry } from '@/features/punishment/evidence/EvidenceList';
import type { PunishmentTypeConfig } from '@/features/punishment/issue/punishment-preview';
import { MANUAL_PUNISHMENTS } from '@/features/punishment/manual-punishments';
import type { PlayerTicket } from '@/features/ticket/tickets';
import { isClosedTicketStatus } from '@/features/ticket/ticket-enums';
import type { LinkedAccountResponse } from '@proto/modl/v1/player_panel_pb.ts';
import { derivePunishmentStatusFromState, getEffectivePunishmentState, type EffectivePunishmentState } from '@/features/punishment/punishment-status';

export type PlayerPunishmentRecord = PlayerDetail['punishments'][number];
export type PunishmentModificationRecord = PlayerPunishmentRecord['modifications'][number];
export type PunishmentEvidenceRecord = PlayerPunishmentRecord['evidence'][number];
export type PlayerNoteRecord = PlayerDetail['notes'][number];
export type PlayerUsernameRecord = PlayerDetail['usernames'][number];
export type PlayerAddressRecord = PlayerDetail['ipAddresses'][number];

export type OffenderLevel = 'low' | 'medium' | 'habitual';
export type PlayerRestriction = 'banned' | 'muted';

export interface PunishmentHistoryEntry {
  readonly punishment: PlayerPunishmentRecord;
  readonly typeName: string;
  readonly punishmentType: PunishmentTypeConfig | undefined;
  readonly effectiveState: EffectivePunishmentState<PunishmentModificationRecord>;
}

export interface LatestIpActivity {
  readonly lastLogin: string | null;
  readonly loginCount: number;
}

export interface PlayerProfile {
  readonly username: string;
  readonly isOnline: boolean;
  readonly restriction: PlayerRestriction | null;
  readonly region: string;
  readonly country: string;
  readonly latestIpActivity: LatestIpActivity | null;
  readonly firstJoined: string | null;
  readonly lastSeen: string | null;
  readonly lastServer: string;
  readonly playtimeSeconds: number;
  readonly social: OffenderLevel;
  readonly gameplay: OffenderLevel;
  readonly previousNames: readonly PlayerUsernameRecord[];
  readonly addresses: readonly PlayerAddressRecord[];
  readonly history: readonly PunishmentHistoryEntry[];
  readonly notes: readonly PlayerNoteRecord[];
  readonly linkedAccounts: readonly LinkedAccountResponse[];
}

const KICK_ORDINAL = MANUAL_PUNISHMENTS.Kick.ordinal;
const LINKED_BAN_ORDINAL = MANUAL_PUNISHMENTS['Linked Ban'].ordinal;
const RECENT_MS = 30 * 24 * 60 * 60 * 1000;
const LIFECYCLE_STATUSES: ReadonlySet<string> = new Set(['active', 'inactive', 'unstarted', 'pardoned']);
const PLACEHOLDER_VALUES: ReadonlySet<string> = new Set(['', '0', 'null', 'undefined', 'false']);

function offenderLevel(value: string): OffenderLevel {
  const normalized = value.trim().toLowerCase();
  if (normalized === 'habitual') return 'habitual';
  if (normalized === 'medium') return 'medium';
  return 'low';
}

function isEnforced(entry: PunishmentHistoryEntry): boolean {
  return entry.effectiveState.effectiveActive && entry.punishment.typeOrdinal !== KICK_ORDINAL;
}

function isPending({ punishment, effectiveState }: PunishmentHistoryEntry): boolean {
  return punishment.typeOrdinal !== KICK_ORDINAL && derivePunishmentStatusFromState(punishment, effectiveState) === 'unstarted';
}

function isRecent(time: number, now: number): boolean {
  return now - time <= RECENT_MS;
}

export function recentHistoryOf(history: readonly PunishmentHistoryEntry[], now: number): readonly PunishmentHistoryEntry[] {
  return history.filter((entry) => isEnforced(entry) || isPending(entry) || isRecent(issuedTime(entry.punishment), now));
}

export function recentTicketsOf(tickets: readonly PlayerTicket[], now: number): readonly PlayerTicket[] {
  return tickets.filter((ticket) => !isClosedTicketStatus(ticket.status) || isRecent(timeOf(ticket.created), now));
}

function restrictionOf(history: readonly PunishmentHistoryEntry[]): PlayerRestriction | null {
  const enforced = history.filter(isEnforced);
  if (enforced.some((entry) => entry.punishment.effectiveCategory === 'BAN')) return 'banned';
  if (enforced.some((entry) => entry.punishment.effectiveCategory === 'MUTE')) return 'muted';
  return null;
}

function latestIpActivityOf(player: PlayerDetail): LatestIpActivity | null {
  const latestIp = player.latestIPData;
  if (latestIp === undefined) return null;
  return { lastLogin: latestIp.lastLogin || latestIp.firstLogin || null, loginCount: latestIp.loginCount };
}

function timeOf(date: string | null): number {
  return date === null ? 0 : new Date(date).getTime();
}

function issuedTime(punishment: PlayerPunishmentRecord): number {
  return timeOf(punishment.issued);
}

function historyEntry(
  punishment: PlayerPunishmentRecord,
  punishmentTypes: readonly PunishmentTypeConfig[],
  now: number,
): PunishmentHistoryEntry {
  const punishmentType = punishmentTypes.find((type) => type.ordinal === punishment.typeOrdinal);
  return {
    punishment,
    typeName: punishmentType?.name ?? punishment.type,
    punishmentType,
    effectiveState: getEffectivePunishmentState(punishment, now),
  };
}

export function buildPlayerProfile(
  player: PlayerDetail,
  linkedAccounts: readonly LinkedAccountResponse[],
  punishmentTypes: readonly PunishmentTypeConfig[],
  now: number,
): PlayerProfile {
  const history = player.punishments
    .map((punishment) => historyEntry(punishment, punishmentTypes, now))
    .sort((a, b) => issuedTime(b.punishment) - issuedTime(a.punishment));
  const latestIpActivity = latestIpActivityOf(player);
  return {
    username: player.usernames.at(-1)?.username ?? '',
    isOnline: player.presence.isOnline,
    restriction: restrictionOf(history),
    region: player.latestIPData?.region ?? '',
    country: player.latestIPData?.country ?? '',
    firstJoined: player.presence.firstJoined,
    latestIpActivity,
    lastSeen: player.presence.lastSeen ?? latestIpActivity?.lastLogin ?? null,
    lastServer: player.lastServer ?? '',
    playtimeSeconds: Math.round(player.playtimeHours * 3600),
    social: offenderLevel(player.social),
    gameplay: offenderLevel(player.gameplay),
    previousNames: player.usernames.slice(0, -1),
    addresses: player.ipAddresses.toReversed(),
    history,
    notes: player.notes,
    linkedAccounts,
  };
}

function meaningfulValue(value: string | undefined): string | null {
  const trimmed = value?.trim() ?? '';
  return PLACEHOLDER_VALUES.has(trimmed) ? null : trimmed;
}

export function displaySeverity(punishment: PlayerPunishmentRecord): string | null {
  if (punishment.typeOrdinal === LINKED_BAN_ORDINAL) return null;
  const severity = meaningfulValue(punishment.severity);
  return severity?.toLowerCase() === 'low' ? 'lenient' : severity;
}

export function displayOffenseStatus(punishment: PlayerPunishmentRecord): string | null {
  if (punishment.typeOrdinal === LINKED_BAN_ORDINAL) return null;
  const status = meaningfulValue(punishment.status);
  return status === null || LIFECYCLE_STATUSES.has(status.toLowerCase()) ? null : status;
}

export function isRecordedPunishment(entry: PunishmentHistoryEntry): boolean {
  return entry.punishment.id !== '';
}

export function hasPunishmentDetails(entry: PunishmentHistoryEntry): boolean {
  const { punishment, effectiveState } = entry;
  return punishment.evidence.length > 0
    || punishment.notes.length > 0
    || punishment.attachedTicketIds.length > 0
    || (punishment.altBlocking === true && isRecordedPunishment(entry))
    || effectiveState.hasModifications;
}

export function toEvidenceEntry(evidence: PunishmentEvidenceRecord): EvidenceEntry {
  return {
    type: evidence.type,
    text: evidence.text,
    url: evidence.url,
    uploadedBy: evidence.uploadedBy,
    uploadedById: evidence.uploadedById,
    uploadedAt: evidence.uploadedAt ?? undefined,
    fileName: evidence.fileName,
    fileType: evidence.fileType,
    fileSize: evidence.fileSize,
  };
}
