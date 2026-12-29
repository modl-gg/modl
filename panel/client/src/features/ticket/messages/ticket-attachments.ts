import type { JsonObject, JsonValue } from '@bufbuild/protobuf';

export interface UploadedTicketAttachment {
  id: string;
  url: string;
  key: string;
  fileName: string;
  fileType: string;
  fileSize: number;
  uploadedAt: string;
}

export type TicketAttachmentInput = Readonly<Record<string, JsonValue>> & {
  readonly url: string;
  readonly fileName: string;
  readonly fileType: string;
  readonly fileSize: number;
};

export function ticketAttachmentInput(attachment: UploadedTicketAttachment): TicketAttachmentInput {
  return {
    id: attachment.id,
    url: attachment.url,
    key: attachment.key,
    fileName: attachment.fileName,
    fileType: attachment.fileType,
    fileSize: attachment.fileSize,
    uploadedAt: attachment.uploadedAt,
  };
}

export function ticketAttachmentStructs(attachments: readonly TicketAttachmentInput[] = []): JsonObject[] {
  return attachments.map((attachment) => ({ ...attachment }));
}
