import { hasStaffChosenDuration, isManualPunishment, playerFacingReason, punishmentOptionsLayout } from '../manual-punishments.ts';
import type { OffenseLevel } from '../punishment-durations.ts';
import {
  DURATION_UNIT_MILLIS,
  OFFENSE_LEVEL_OPTIONS,
  isPermanentUntilIdentityChange,
  type PunishmentSeverity,
} from './punishment-preview.ts';

export type PunishmentFormIssue =
  | 'missingCategory'
  | 'missingSeverity'
  | 'invalidDuration'
  | 'missingLinkedBan'
  | 'unknownType';

export interface PunishmentFormIssueKeys {
  readonly title: string;
  readonly description: string;
}

export const PUNISHMENT_FORM_ISSUE_KEYS: Readonly<Record<PunishmentFormIssue, PunishmentFormIssueKeys>> = {
  missingCategory: { title: 'punishment.missingInfo', description: 'punishment.selectCategory' },
  missingSeverity: { title: 'punishment.missingInfo', description: 'punishment.selectSeverityLevel' },
  invalidDuration: { title: 'punishment.invalidDuration', description: 'punishment.invalidDurationDesc' },
  missingLinkedBan: { title: 'punishment.missingInfo', description: 'punishment.selectLinkedBan' },
  unknownType: { title: 'punishment.invalidType', description: 'punishment.unknownType' },
};

export class PunishmentFormError extends Error {
  readonly issue: PunishmentFormIssue;

  constructor(issue: PunishmentFormIssue) {
    super(issue);
    this.name = 'PunishmentFormError';
    this.issue = issue;
  }
}

export interface PunishmentFormDuration {
  readonly value: number;
  readonly unit: string;
}

export interface PunishmentRequestForm {
  readonly selectedTypeOrdinal?: number | undefined;
  readonly selectedSeverity?: PunishmentSeverity | undefined;
  readonly selectedOffenseLevel?: OffenseLevel | undefined;
  readonly duration?: PunishmentFormDuration | undefined;
  readonly isPermanent?: boolean | undefined;
  readonly reason?: string | undefined;
  readonly evidence?: readonly PunishmentEvidenceEntry[] | undefined;
  readonly staffNotes?: string | undefined;
  readonly altBlocking?: boolean | undefined;
  readonly statWiping?: boolean | undefined;
  readonly voiceMute?: boolean | undefined;
  readonly silentPunishment?: boolean | undefined;
  readonly attachReports?: readonly string[] | undefined;
  readonly banToLink?: string | undefined;
}

export interface PunishmentRequestType {
  readonly name: string;
  readonly ordinal?: number | undefined;
  readonly singleSeverityPunishment?: boolean | undefined;
  readonly permanentUntilSkinChange?: boolean | undefined;
  readonly permanentUntilUsernameChange?: boolean | undefined;
  readonly voiceToggleDefault?: boolean | undefined;
  readonly silentToggleDefault?: boolean | undefined;
}

export interface PunishmentRequestContext {
  readonly punishmentTypes: readonly PunishmentRequestType[];
  readonly ticketIds?: readonly string[] | undefined;
}

export interface PunishmentNoteInit {
  readonly text: string;
}

export type PunishmentEvidenceType = 'file' | 'url' | 'text';

export interface UploadedEvidenceFile {
  readonly url: string;
  readonly fileName: string;
  readonly fileType: string;
  readonly fileSize: number;
}

export interface PunishmentEvidenceEntry {
  readonly text: string;
  readonly file: UploadedEvidenceFile | null;
}

export interface PunishmentEvidenceInit {
  readonly text: string;
  readonly type: PunishmentEvidenceType;
  readonly fileUrl?: string | undefined;
  readonly fileName?: string | undefined;
  readonly fileType?: string | undefined;
  readonly fileSize?: number | undefined;
}

export interface PunishmentApplicationData {
  readonly silent?: boolean | undefined;
  readonly altBlocking?: true | undefined;
  readonly wipeAfterExpiry?: true | undefined;
  readonly voiceMute?: boolean | undefined;
  readonly linkedBanId?: string | undefined;
}

export interface PunishmentApplicationRequest {
  readonly typeOrdinal: number;
  readonly reason?: string | undefined;
  readonly severity?: string | undefined;
  readonly status?: string | undefined;
  readonly duration?: number | undefined;
  readonly notes: readonly PunishmentNoteInit[];
  readonly evidence: readonly PunishmentEvidenceInit[];
  readonly attachedTicketIds: readonly string[];
  readonly data: PunishmentApplicationData;
}

export type PunishmentRequestResult =
  | { readonly ok: true; readonly request: PunishmentApplicationRequest }
  | { readonly ok: false; readonly issue: PunishmentFormIssue };

const SEVERITY_REQUEST_VALUES = {
  Lenient: 'lenient',
  Regular: 'regular',
  Aggravated: 'severe',
} as const satisfies Record<PunishmentSeverity, string>;

const SINGLE_SEVERITY = 'single';
const WEB_PROTOCOLS: ReadonlySet<string> = new Set(['http:', 'https:']);

export function durationToMilliseconds(duration: PunishmentFormDuration): number | null {
  const multiplier = DURATION_UNIT_MILLIS.get(duration.unit);
  return multiplier === undefined ? null : duration.value * multiplier;
}

export function isWebUrl(text: string): boolean {
  try {
    return WEB_PROTOCOLS.has(new URL(text).protocol);
  } catch {
    return false;
  }
}

function hasValidManualDuration(duration: PunishmentFormDuration | undefined): boolean {
  return duration !== undefined && duration.value > 0 && DURATION_UNIT_MILLIS.has(duration.unit);
}

export function durationInputValue(value: number | undefined): number | '' {
  return value !== undefined && value > 0 ? value : '';
}

export function parseDurationInput(text: string): number {
  const value = Number.parseInt(text, 10);
  return Number.isFinite(value) && value > 0 ? value : 0;
}

export function punishmentFormIssue(form: PunishmentRequestForm, punishmentType: PunishmentRequestType): PunishmentFormIssue | null {
  const category = punishmentType.name;
  const singleSeverity = punishmentType.singleSeverityPunishment === true;
  if (isPermanentUntilIdentityChange(punishmentType)) return null;
  if (!singleSeverity && form.selectedSeverity === undefined && !isManualPunishment(category)) return 'missingSeverity';
  if (hasStaffChosenDuration(category) && form.isPermanent !== true && !hasValidManualDuration(form.duration)) return 'invalidDuration';
  if (punishmentOptionsLayout(category).kind === 'linkedBanSearch' && nonBlank(form.banToLink) === undefined) return 'missingLinkedBan';
  return null;
}

function severityAndStatus(
  form: PunishmentRequestForm,
  punishmentType: PunishmentRequestType,
): { severity?: string | undefined; status?: string | undefined } {
  if (isManualPunishment(punishmentType.name) || isPermanentUntilIdentityChange(punishmentType)) return {};
  if (punishmentType.singleSeverityPunishment === true) {
    return {
      severity: SINGLE_SEVERITY,
      status: OFFENSE_LEVEL_OPTIONS.find((level) => level.id === form.selectedOffenseLevel)?.status,
    };
  }
  return form.selectedSeverity === undefined ? {} : { severity: SEVERITY_REQUEST_VALUES[form.selectedSeverity] };
}

function manualDuration(form: PunishmentRequestForm, category: string): number | undefined {
  if (!hasStaffChosenDuration(category) || form.isPermanent === true || form.duration === undefined) return undefined;
  return durationToMilliseconds(form.duration) ?? undefined;
}

function nonBlank(value: string | undefined): string | undefined {
  const trimmed = value?.trim() ?? '';
  return trimmed === '' ? undefined : trimmed;
}

export function voiceToggleState(form: PunishmentRequestForm, punishmentType: PunishmentRequestType): boolean | undefined {
  if (punishmentType.voiceToggleDefault === undefined) return undefined;
  return form.voiceMute ?? punishmentType.voiceToggleDefault;
}

export function silentToggleState(form: PunishmentRequestForm, punishmentType: PunishmentRequestType): boolean | undefined {
  if (punishmentType.silentToggleDefault === undefined) return undefined;
  return form.silentPunishment ?? punishmentType.silentToggleDefault;
}

function staffVoiceChoice(form: PunishmentRequestForm, punishmentType: PunishmentRequestType): boolean | undefined {
  return punishmentType.voiceToggleDefault === undefined ? undefined : form.voiceMute;
}

function applicationData(form: PunishmentRequestForm, punishmentType: PunishmentRequestType): PunishmentApplicationData {
  return {
    silent: silentToggleState(form, punishmentType),
    altBlocking: form.altBlocking === true ? true : undefined,
    wipeAfterExpiry: form.statWiping === true ? true : undefined,
    voiceMute: staffVoiceChoice(form, punishmentType),
    linkedBanId: nonBlank(form.banToLink),
  };
}

function attachedTicketIds(contextTicketIds: readonly string[], reports: readonly string[]): string[] {
  const ids = [...contextTicketIds, ...reports].map((id) => id.trim());
  return [...new Set(ids.filter((id) => id !== ''))];
}

export function textEvidenceType(text: string): 'url' | 'text' {
  return isWebUrl(text) ? 'url' : 'text';
}

export function evidenceInit(entry: PunishmentEvidenceEntry): PunishmentEvidenceInit | null {
  const text = entry.text.trim();
  if (entry.file !== null) {
    const { url, fileName, fileType, fileSize } = entry.file;
    return { text: text || fileName, type: 'file', fileUrl: url, fileName, fileType, fileSize };
  }
  return text === '' ? null : { text, type: textEvidenceType(text) };
}

function punishmentEvidence(entries: readonly PunishmentEvidenceEntry[]): PunishmentEvidenceInit[] {
  return entries.flatMap((entry) => evidenceInit(entry) ?? []);
}

function staffNotes(staffNotesText: string | undefined): PunishmentNoteInit[] {
  const text = staffNotesText?.trim() ?? '';
  return text === '' ? [] : [{ text }];
}

export function buildPunishmentRequest(form: PunishmentRequestForm, context: PunishmentRequestContext): PunishmentRequestResult {
  const typeOrdinal = form.selectedTypeOrdinal;
  if (typeOrdinal === undefined) return { ok: false, issue: 'missingCategory' };

  const punishmentType = context.punishmentTypes.find((type) => type.ordinal === typeOrdinal);
  if (punishmentType === undefined) return { ok: false, issue: 'unknownType' };
  const issue = punishmentFormIssue(form, punishmentType);
  if (issue !== null) return { ok: false, issue };

  return {
    ok: true,
    request: {
      typeOrdinal,
      reason: playerFacingReason(punishmentType.name, form.reason),
      ...severityAndStatus(form, punishmentType),
      notes: staffNotes(form.staffNotes),
      evidence: punishmentEvidence(form.evidence ?? []),
      attachedTicketIds: attachedTicketIds(context.ticketIds ?? [], form.attachReports ?? []),
      duration: manualDuration(form, punishmentType.name),
      data: applicationData(form, punishmentType),
    },
  };
}
