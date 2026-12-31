import { senderTypeLabelKey, type TicketMessageView } from '../ticket-view.ts';

const PREVIEW_LENGTH = 160;
const LINK = /!?\[([^\]]*)\]\([^)]*\)/g;
const LINE_MARKER = /^\s*(?:#{1,6}|[-*+]|\d+\.)\s+/;
const TEXT_MARKERS = /\*\*|~~|`+/g;

export function messagePreview({ content, attachments }: Pick<TicketMessageView, 'content' | 'attachments'>): string {
  const text = content
    .split('\n')
    .filter((line) => !line.startsWith('>'))
    .map((line) => line.replace(LINE_MARKER, '').replace(LINK, '$1').replace(TEXT_MARKERS, '').trim())
    .filter((line) => line !== '')
    .join(' ')
    .slice(0, PREVIEW_LENGTH);
  return text || (attachments[0]?.fileName ?? '');
}

export function isNamedSender({ sender }: Pick<TicketMessageView, 'sender'>): boolean {
  return sender !== '' && sender !== 'user';
}

export function messageSenderName(message: TicketMessageView, translate: (key: string) => string): string {
  return isNamedSender(message) ? message.sender : translate(senderTypeLabelKey(message));
}
