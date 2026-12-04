import { z } from './zod.ts';

const CHAT_MESSAGES_HEADER = '**Chat Messages:**';
const CHAT_SECTION_END = /\n[ \t]*\n|\n\*\*[^*]+\*\*:|$/;
const BACKEND_CHAT_LINE = /^`\[([^\]\n]*)\]` \*\*([^*\n]+)\*\*: (.*)$/;
const EPOCH_MILLIS = /^\d+$/;
const MARKDOWN_SPECIAL_CHARACTER = /[\\`*_{}[\]()#+\-.!|<>~]/g;
const MARKDOWN_ESCAPED_CHARACTER = /\\([\\`*_{}[\]()#+\-.!|<>~])/g;

const chatMessageSchema = z.object({
  username: z.string().regex(/^\.?[A-Za-z0-9_ ]{1,32}$/),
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

export function formatChatTimestamp(timestamp: string | number | undefined, unknownTimeLabel: string): string {
  if (timestamp === undefined || timestamp === '') {
    return unknownTimeLabel;
  }
  const date = chatTimestampDate(timestamp);
  return Number.isNaN(date.getTime()) ? unknownTimeLabel : date.toLocaleString();
}

function formatChatMessageLine(line: string, unknownTimeLabel: string, markPlayers: boolean): string {
  const message = parseChatMessageLine(line.trim());
  if (!message) {
    return `  \n${line}`;
  }
  const timestamp = formatChatTimestamp(message.timestamp, unknownTimeLabel);
  return `  \n[${timestamp}] ${chatSpeaker(message.username, markPlayers)}: ${escapeMarkdownText(message.message)}`;
}

function chatSpeaker(username: string, markPlayers: boolean): string {
  return markPlayers ? `**[PLAYER:${username}]**` : `**${username}**`;
}

export function formatChatMessagesSection(content: string, unknownTimeLabel: string, markPlayers = false): string {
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
    .map((line) => formatChatMessageLine(line, unknownTimeLabel, markPlayers))
    .join('');

  return beforeChat + CHAT_MESSAGES_HEADER + formattedMessages + afterChat;
}

export function processMarkdownContent(content: string, disableClickablePlayers: boolean, unknownTimeLabel: string): string {
  if (!content) return '';
  return formatChatMessagesSection(content, unknownTimeLabel, !disableClickablePlayers);
}
