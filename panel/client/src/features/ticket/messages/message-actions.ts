import { ticketConversationPath } from '../ticket-view.ts';

const MESSAGE_ANCHOR = '#message-';
const QUOTE_END = '…\n\n';
const SHORTEST_QUOTE = 5;

export function messageLink(origin: string, ticketId: string, messageId: string): string {
  return `${origin}${ticketConversationPath(ticketId)}${MESSAGE_ANCHOR}${encodeURIComponent(messageId)}`;
}

export function linkedMessageId(hash: string): string | undefined {
  if (!hash.startsWith(MESSAGE_ANCHOR)) return undefined;
  try {
    return decodeURIComponent(hash.slice(MESSAGE_ANCHOR.length)) || undefined;
  } catch {
    return undefined;
  }
}

export function withQuote(draft: string, message: string, maxLength: number): string {
  const quote = message
    .split('\n')
    .filter((line) => !line.startsWith('>'))
    .join('\n')
    .trim()
    .split('\n')
    .map((line) => `> ${line}`.trimEnd())
    .join('\n');
  const typed = draft.trimEnd();
  const before = typed === '' ? '' : `${typed}\n\n`;
  const room = maxLength - before.length - QUOTE_END.length;
  if (room < SHORTEST_QUOTE) return draft;
  return quote.length <= room ? `${before}${quote}\n\n` : `${before}${quote.slice(0, room)}${QUOTE_END}`;
}
