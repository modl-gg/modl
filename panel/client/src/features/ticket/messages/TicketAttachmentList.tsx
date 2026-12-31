import { AttachmentList } from '@/features/attachment/AttachmentList';

interface SentAttachment {
  readonly url?: string | undefined;
  readonly fileName?: string | undefined;
}

export function TicketAttachmentList({ attachments }: { readonly attachments: readonly SentAttachment[] }) {
  return <AttachmentList files={attachments.map(({ url = '', fileName = '' }) => ({ url, name: fileName }))} />;
}
