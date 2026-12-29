import { create, type JsonObject } from '@bufbuild/protobuf';
import {
  PanelAddModificationRequestSchema,
  PanelCreatePunishmentRequestSchema,
  type PanelAddModificationRequest,
  type PanelCreatePunishmentRequest,
} from '@proto/modl/v1/punishment_panel_pb.ts';
import { definedJsonFields } from '@/api/proto-ui.ts';
import type { PunishmentApplicationData, PunishmentApplicationRequest } from './punishment-request.ts';
import { addReplyRequest, type TicketReplyInput } from '@/features/ticket/ticket-wire.ts';

export interface ReportReplyInput {
  readonly ticketId: string;
  readonly reply: TicketReplyInput;
}

export interface PunishmentModificationInput {
  readonly modificationType: string;
  readonly reason?: string | undefined;
  readonly newDurationMs?: number | undefined;
  readonly appealTicketId?: string | undefined;
  readonly appealReply?: TicketReplyInput | undefined;
}

function wholeMillis(durationMs: number | undefined): bigint | undefined {
  return durationMs === undefined ? undefined : BigInt(Math.trunc(durationMs));
}

export function punishmentDataJson(data: PunishmentApplicationData): JsonObject {
  return definedJsonFields({
    silent: data.silent,
    altBlocking: data.altBlocking,
    wipeAfterExpiry: data.wipeAfterExpiry,
    voiceMute: data.voiceMute,
    linkedBanId: data.linkedBanId,
  });
}

export function createPunishmentRequest(
  request: PunishmentApplicationRequest,
  reportReply: ReportReplyInput | undefined,
): PanelCreatePunishmentRequest {
  return create(PanelCreatePunishmentRequestSchema, {
    typeOrdinal: request.typeOrdinal,
    reason: request.reason,
    duration: wholeMillis(request.duration),
    severity: request.severity,
    status: request.status,
    notes: request.notes.map((note) => ({ text: note.text })),
    evidence: request.evidence.map((item) => ({
      text: item.text,
      type: item.type,
      fileUrl: item.fileUrl,
      fileName: item.fileName,
      fileType: item.fileType,
      fileSize: item.fileSize === undefined ? undefined : BigInt(item.fileSize),
    })),
    attachedTicketIds: [...request.attachedTicketIds],
    data: punishmentDataJson(request.data),
    reportReply: reportReply === undefined
      ? undefined
      : { ticketId: reportReply.ticketId, reply: addReplyRequest(reportReply.reply) },
  });
}

export function modificationRequest(modification: PunishmentModificationInput): PanelAddModificationRequest {
  return create(PanelAddModificationRequestSchema, {
    type: modification.modificationType,
    reason: modification.reason,
    effectiveDuration: wholeMillis(modification.newDurationMs),
    appealTicketId: modification.appealTicketId,
    appealReply: modification.appealReply === undefined ? undefined : addReplyRequest(modification.appealReply),
  });
}
