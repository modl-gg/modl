interface TextNode {
  type: string;
  value?: string;
  url?: string;
  children?: TextNode[];
}

const WEB_ADDRESS = /\bhttps?:\/\/[^\s<>"'`]+/gi;
const TRAILING_PUNCTUATION: ReadonlySet<string> = new Set('.,;:!?*_~');
const NEVER_LINKED: ReadonlySet<string> = new Set(['link', 'linkReference', 'definition']);

function addressOf(match: string): string {
  const opensBracket = match.includes('(');
  const isTrailing = (character: string) => TRAILING_PUNCTUATION.has(character) || (character === ')' && !opensBracket);
  let end = match.length;
  while (end > 0 && isTrailing(match.charAt(end - 1))) end -= 1;
  return match.slice(0, end);
}

function withLinks(text: string): TextNode[] {
  const nodes: TextNode[] = [];
  let end = 0;
  for (const match of text.matchAll(WEB_ADDRESS)) {
    const address = addressOf(match[0]);
    if (!URL.canParse(address)) continue;
    if (match.index > end) nodes.push({ type: 'text', value: text.slice(end, match.index) });
    nodes.push({ type: 'link', url: address, children: [{ type: 'text', value: address }] });
    end = match.index + address.length;
  }
  if (end < text.length) nodes.push({ type: 'text', value: text.slice(end) });
  return nodes;
}

function linkInside(node: TextNode): void {
  if (node.children === undefined || NEVER_LINKED.has(node.type)) return;
  node.children = node.children.flatMap((child) => {
    if (child.type === 'text' && child.value !== undefined) return withLinks(child.value);
    linkInside(child);
    return [child];
  });
}

export function linkAddresses(): (tree: TextNode) => void {
  return linkInside;
}
