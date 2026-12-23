import { create } from '@bufbuild/protobuf';
import {
  ProcessingAcknowledgementInputSchema,
  ProcessingAcknowledgementKind,
  type ProcessingAcknowledgement,
  type ProcessingAcknowledgementInput,
} from '@proto/modl/v1/settings_pb.ts';
import { tsToIso } from '@/lib/proto-ui';

export type AcknowledgementKindId = 'voiceEvidence' | 'reportTranscription' | 'liveTranscription' | 'publicScreening' | 'providerTraining';

export interface ProcessingAcknowledgementValue {
  kind: AcknowledgementKindId;
  textRevision: number;
  acknowledgedBy: string;
  acknowledgedAt: string | null;
}

export const ACKNOWLEDGEMENT_TEXT_REVISIONS: Readonly<Record<AcknowledgementKindId, number>> = {
  voiceEvidence: 1,
  reportTranscription: 1,
  liveTranscription: 1,
  publicScreening: 1,
  providerTraining: 1,
};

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
      : [{ kind, textRevision: entry.textRevision, acknowledgedBy: entry.acknowledgedBy, acknowledgedAt: tsToIso(entry.acknowledgedAt) }];
  });
}

export function acknowledgementInputs(kinds: readonly AcknowledgementKindId[]): ProcessingAcknowledgementInput[] {
  return kinds.map((kind) => create(ProcessingAcknowledgementInputSchema, {
    kind: WIRE_KINDS[kind],
    textRevision: ACKNOWLEDGEMENT_TEXT_REVISIONS[kind],
  }));
}

export function holdsAcknowledgement(recorded: readonly ProcessingAcknowledgementValue[], kind: AcknowledgementKindId): boolean {
  return recorded.some((entry) => entry.kind === kind && entry.textRevision >= ACKNOWLEDGEMENT_TEXT_REVISIONS[kind]);
}
