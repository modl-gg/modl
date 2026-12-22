import { z } from './zod.ts';
import { PLAYER_NAME_PATTERN } from './player-names.ts';

export interface ChatTimeFormat {
  readonly unknown: string;
  readonly format: (date: Date) => string;
}

const CHAT_MESSAGES_HEADER = '**Chat Messages:**';
const CHAT_SECTION_END = /\n[ \t]*\n|\n\*\*[^*]+\*\*:|$/;
const BACKEND_CHAT_LINE = /^`\[([^\]\n]*)\]` \*\*([.*+]?[A-Za-z0-9_]{1,16})\*\*: (.*)$/;
const EPOCH_MILLIS = /^\d+$/;
const MARKDOWN_SPECIAL_CHARACTER = /[\\`*_{}[\]()#+\-.!|<>~]/g;
const MARKDOWN_ESCAPED_CHARACTER = /\\([\\`*_{}[\]()#+\-.!|<>~])/g;

const chatMessageSchema = z.object({
  username: z.string().regex(PLAYER_NAME_PATTERN),
  message: z.string().min(1),
  timestamp: z.union([z.string(), z.number()]).optional().catch(undefined),
});

type ChatMessage = z.infer<typeof chatMessageSchema>;

function parseJsonChatMessageLine(trimmedLine: string): ChatMessage | null {
  if (!trimmedLine.startsWith('{') || !trimmedLine.includes('"username"') || !trimmedLine.includes('"message"')) {
    return null;
  }
  try {
    const parsed: unknown = JSON.parse(trimmedLine);
    return chatMessageSchema.safeParse(parsed).data ?? null;
  } catch {
    return null;
  }
}

function parseBackendChatMessageLine(trimmedLine: string): ChatMessage | null {
  const match = BACKEND_CHAT_LINE.exec(trimmedLine);
  if (match === null) {
    return null;
  }
  return chatMessageSchema.safeParse({ timestamp: match[1], username: match[2], message: match[3] }).data ?? null;
}

function parseChatMessageLine(trimmedLine: string): ChatMessage | null {
  return parseJsonChatMessageLine(trimmedLine) ?? parseBackendChatMessageLine(trimmedLine);
}

function escapeMarkdownText(text: string): string {
  return text.replace(/[\r\n]+/g, ' ').replace(MARKDOWN_SPECIAL_CHARACTER, '\\$&');
}

export function unescapeMarkdownText(text: string): string {
  return text.replace(MARKDOWN_ESCAPED_CHARACTER, '$1');
}

function chatTimestampDate(timestamp: string | number): Date {
  if (typeof timestamp === 'string' && EPOCH_MILLIS.test(timestamp.trim())) {
    return new Date(Number(timestamp.trim()));
  }
  return new Date(timestamp);
}

export function formatChatTimestamp(timestamp: string | number | undefined, time: ChatTimeFormat): string {
  if (timestamp === undefined || timestamp === '') {
    return time.unknown;
  }
  const date = chatTimestampDate(timestamp);
  return Number.isNaN(date.getTime()) ? time.unknown : time.format(date);
}

function formatChatMessageLine(line: string, time: ChatTimeFormat, markPlayers: boolean): string {
  const message = parseChatMessageLine(line.trim());
  if (!message) {
    return `  \n${escapeMarkdownText(line)}`;
  }
  const timestamp = formatChatTimestamp(message.timestamp, time);
  return `  \n[${timestamp}] ${chatSpeaker(message.username, markPlayers)}: ${escapeMarkdownText(message.message)}`;
}

function chatSpeaker(username: string, markPlayers: boolean): string {
  const speaker = escapeMarkdownText(username);
  return markPlayers ? `**[PLAYER:${speaker}]**` : `**${speaker}**`;
}

export function formatChatMessagesSection(content: string, time: ChatTimeFormat, markPlayers = false): string {
  const chatHeaderIndex = content.indexOf(CHAT_MESSAGES_HEADER);
  if (chatHeaderIndex === -1) {
    return content;
  }
  const beforeChat = content.substring(0, chatHeaderIndex);
  const afterChatHeader = content.substring(chatHeaderIndex + CHAT_MESSAGES_HEADER.length);
  const chatSectionEnd = afterChatHeader.search(CHAT_SECTION_END);
  const chatSection = afterChatHeader.substring(0, chatSectionEnd);
  const afterChat = afterChatHeader.substring(chatSectionEnd);

  const formattedMessages = chatSection
    .split('\n')
    .filter((line) => line.trim() !== '')
    .map((line) => formatChatMessageLine(line, time, markPlayers))
    .join('');

  return beforeChat + CHAT_MESSAGES_HEADER + formattedMessages + afterChat;
}

export function processMarkdownContent(content: string, disableClickablePlayers: boolean, time: ChatTimeFormat): string {
  if (!content) return '';
  return formatChatMessagesSection(content, time, !disableClickablePlayers);
}
