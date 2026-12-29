import { create } from '@bufbuild/protobuf';
import {
  ProcessingAcknowledgementInputSchema,
  ProcessingAcknowledgementKind,
  type AcknowledgementRequirement,
  type ProcessingAcknowledgement,
  type ProcessingAcknowledgementInput,
} from '@proto/modl/v1/settings_pb.ts';
import { tsToIso } from '@/api/proto-ui';

export type AcknowledgementKindId = 'voiceEvidence' | 'reportTranscription' | 'liveTranscription' | 'publicScreening' | 'providerTraining';

export interface ProcessingAcknowledgementValue {
  kind: AcknowledgementKindId;
  textRevision: number;
  acknowledgedBy: string;
  acknowledgedAt: string | null;
  subject: string | null;
}

export type AcknowledgementRequirements = Readonly<Partial<Record<AcknowledgementKindId, number>>>;

export interface AcknowledgementRequest {
  kind: AcknowledgementKindId;
  textRevision: number;
  subject?: string;
}

const KINDS: Record<ProcessingAcknowledgementKind, AcknowledgementKindId | null> = {
  [ProcessingAcknowledgementKind.UNSPECIFIED]: null,
  [ProcessingAcknowledgementKind.VOICE_EVIDENCE]: 'voiceEvidence',
  [ProcessingAcknowledgementKind.REPORT_TRANSCRIPTION]: 'reportTranscription',
  [ProcessingAcknowledgementKind.LIVE_TRANSCRIPTION]: 'liveTranscription',
  [ProcessingAcknowledgementKind.PUBLIC_SCREENING]: 'publicScreening',
  [ProcessingAcknowledgementKind.PROVIDER_TRAINING]: 'providerTraining',
};

const WIRE_KINDS: Record<AcknowledgementKindId, ProcessingAcknowledgementKind> = {
  voiceEvidence: ProcessingAcknowledgementKind.VOICE_EVIDENCE,
  reportTranscription: ProcessingAcknowledgementKind.REPORT_TRANSCRIPTION,
  liveTranscription: ProcessingAcknowledgementKind.LIVE_TRANSCRIPTION,
  publicScreening: ProcessingAcknowledgementKind.PUBLIC_SCREENING,
  providerTraining: ProcessingAcknowledgementKind.PROVIDER_TRAINING,
};

export function toAcknowledgements(recorded: readonly ProcessingAcknowledgement[]): ProcessingAcknowledgementValue[] {
  return recorded.flatMap((entry) => {
    const kind = KINDS[entry.kind];
    return kind === null
      ? []
      : [{
        kind,
        textRevision: entry.textRevision,
        acknowledgedBy: entry.acknowledgedBy,
        acknowledgedAt: tsToIso(entry.acknowledgedAt),
        subject: entry.subject === '' ? null : entry.subject,
      }];
  });
}

export function toRequirements(requirements: readonly AcknowledgementRequirement[]): AcknowledgementRequirements {
  const revisions: Partial<Record<AcknowledgementKindId, number>> = {};
  for (const requirement of requirements) {
    const kind = KINDS[requirement.kind];
    if (kind !== null) revisions[kind] = requirement.textRevision;
  }
  return revisions;
}

export function acknowledgementRequest(requirements: AcknowledgementRequirements, kind: AcknowledgementKindId,
  subject?: string): AcknowledgementRequest {
  return { kind, textRevision: requirements[kind] ?? 0, ...(subject === undefined ? {} : { subject }) };
}

export function acknowledgementInputs(requests: readonly AcknowledgementRequest[]): ProcessingAcknowledgementInput[] {
  return requests.map((request) => create(ProcessingAcknowledgementInputSchema, {
    kind: WIRE_KINDS[request.kind],
    textRevision: request.textRevision,
    subject: request.subject ?? '',
  }));
}

export function holdsAcknowledgement(recorded: readonly ProcessingAcknowledgementValue[], requirements: AcknowledgementRequirements,
  kind: AcknowledgementKindId, subject: string | null): boolean {
  const revision = requirements[kind];
  return revision !== undefined
    && recorded.some((entry) => entry.kind === kind && entry.subject === subject && entry.textRevision === revision);
}
