import type { LogLine } from "../../lib/console/logs";
import { THEME } from "../studio/theme";
import { escapeHtml, REVEAL_SCRIPT, sceneHtml, windowFrame } from "./document";

export interface ConsolePick {
  pattern: RegExp;
  highlightGroup?: number;
  name?: string;
}

export interface ConsoleLine {
  meta: string;
  text: string;
  highlight: string | null;
  name: string | null;
}

export function lineIndex(lines: readonly ConsoleLine[], name: string): number {
  const index = lines.findIndex((line) => line.name === name);
  if (index === -1) throw new Error(`no console line is named ${name}`);
  return index;
}

const PREFIX = /^(\[\d{2}:\d{2}:\d{2} [A-Z]+\]:?)\s+(.*)$/;
export function consoleLine(raw: string, pick: ConsolePick): ConsoleLine {
  const match = PREFIX.exec(raw);
  const text = match?.[2] ?? raw;
  const group = pick.highlightGroup;
  const highlight = group === undefined ? null : (pick.pattern.exec(text)?.[group] ?? null);
  if (group !== undefined && highlight === null) throw new Error(`the console line "${text}" has nothing to highlight`);
  return { meta: match?.[1] ?? "", text, highlight, name: pick.name ?? null };
}

export function pickConsoleLines(lines: readonly LogLine[], picks: readonly ConsolePick[]): ConsoleLine[] {
  const found = picks.map((pick) => {
    const index = lines.findIndex((line) => pick.pattern.test(line.text));
    const line = lines[index];
    if (!line) throw new Error(`no console line matches ${pick.pattern.toString()}`);
    return { index, line: consoleLine(line.text, pick) };
  });
  return found.sort((left, right) => left.index - right.index).map((entry) => entry.line);
}

const STYLE = `
.console{font:15px/1.7 ${THEME.mono};color:${THEME.foreground}}
.console .line{white-space:pre-wrap;word-break:break-word}
.console .meta{color:${THEME.muted}}
mark{background:none;color:inherit;border:1px solid transparent;border-radius:4px;padding:0 3px;margin:0 -4px;transition:color .3s ease,border-color .3s ease}
mark.on{color:${THEME.accent};border-color:${THEME.accent}}
`;

export function consoleLineHtml(line: ConsoleLine, attributes: string): string {
  const highlight = line.highlight;
  const text = highlight === null ? escapeHtml(line.text) : escapeHtml(line.text).replace(escapeHtml(highlight), () => `<mark>${escapeHtml(highlight)}</mark>`);
  const meta = line.meta === "" ? "" : `<span class="meta">${escapeHtml(line.meta)}</span> `;
  const indent = line.meta === "" ? 0 : line.meta.length + 1;
  return `<div ${attributes} style="padding-left:${String(indent)}ch;text-indent:-${String(indent)}ch">${meta}${text}</div>`;
}

export function consoleScene(title: string, lines: readonly ConsoleLine[]): string {
  return sceneHtml({
    style: STYLE,
    body: windowFrame(title, `<div class="console">${lines.map((line) => consoleLineHtml(line, 'class="line reveal"')).join("")}</div>`),
    script: REVEAL_SCRIPT,
  });
}
