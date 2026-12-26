export interface QuotedRange {
  readonly start: number;
  readonly end: number;
}

const SYNTAX_CHARACTERS = /[\\^$.*+?()[\]{}|/]/g;
const WHITESPACE_RUN = /\s+/;

export function quotedRange(text: string, quoted: string): QuotedRange | null {
  const trimmed = quoted.trim();
  if (trimmed === '') return null;
  const pattern = trimmed
    .split(WHITESPACE_RUN)
    .map((word) => word.replace(SYNTAX_CHARACTERS, '\\$&'))
    .join('\\s+');
  const match = new RegExp(pattern, 'iu').exec(text);
  return match === null ? null : { start: match.index, end: match.index + match[0].length };
}
