export interface UploadedMedia {
  readonly name: string;
  readonly url: string;
  readonly contentType: string;
}

const LABEL_SPECIALS = /[\\[\]]/g;
const DESTINATION_SPECIALS = /[\s()<>]/g;
const PARAGRAPH_BREAK = '\n\n';

function escapedLabel(name: string): string {
  return name.replace(LABEL_SPECIALS, (character) => `\\${character}`);
}

function percentEncoded(character: string): string {
  const encoded = encodeURIComponent(character);
  return encoded === character ? `%${character.charCodeAt(0).toString(16).toUpperCase()}` : encoded;
}

function escapedDestination(url: string): string {
  return url.replace(DESTINATION_SPECIALS, percentEncoded);
}

export function mediaMarkdown(media: UploadedMedia): string {
  const link = `[${escapedLabel(media.name)}](${escapedDestination(media.url)})`;
  return media.contentType.startsWith('image/') ? `!${link}` : link;
}

function separatorAfter(before: string): string {
  if (before === '' || before.endsWith(PARAGRAPH_BREAK)) return '';
  return before.endsWith('\n') ? '\n' : PARAGRAPH_BREAK;
}

function separatorBefore(after: string): string {
  if (after === '' || after.startsWith(PARAGRAPH_BREAK)) return '';
  return after.startsWith('\n') ? '\n' : PARAGRAPH_BREAK;
}

export function blockInsertion(before: string, after: string, block: string): string {
  return `${separatorAfter(before)}${block}${separatorBefore(after)}`;
}
