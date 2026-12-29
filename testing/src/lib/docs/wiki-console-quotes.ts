import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import type { AST } from "@eslint-community/regexpp";
import { regexSamples, topLevelAlternatives, variableParts, matchingFlags } from "../contract/regex-samples";
import { escapeRegExp } from "../util";

export interface WikiQuote {
  page: string;
  line: number;
  text: string;
}

interface QuotePart {
  text: string;
  placeholder: boolean;
}

type VariableSpan = readonly [number, number];

interface SampledQuote {
  text: string;
  placeholders: readonly VariableSpan[];
}

interface LinePrefixes {
  lead: string;
  patterns: readonly RegExp[];
}

interface HarnessPattern {
  ignoreCase: boolean;
  samples: readonly string[];
  prefixes: readonly LinePrefixes[];
}

const QUOTING_TABLE_HEADERS = new Set(["Message", "Reason contains", "Symptom"]);
const FENCE = /^\s*```(.*)$/;
const CONSOLE_FENCE = "log";
const TABLE_ROW = /^\s*\|/;
const TABLE_RULE = /^:?-+:?$/;
const CODE_SPAN = /`([^`]+)`/g;
const PRINTED_SPAN = /\bprints `([^`]+)`/g;
const LOGGER_TAG = "[modl] ";
const COMMAND_PREFIX = "/";
const PLACEHOLDER = /(<[^<>]+>|\.\.\.)/;
const OMISSION = "...";
const WHITESPACE = /\s/;
const WORD_EDGE_START = /^\w/;
const WORD_EDGE_END = /\w$/;
const TRAILING_CUT = "[\\s;,:]*";
const PLACEHOLDER_SAMPLES: Readonly<Record<string, string>> = {
  "<n>": "5",
  "<url>": "https://panel.example.com",
  "<uuid>": "00000000-0000-0000-0000-000000000000",
  "<file>": "config.yml",
};
const DEFAULT_PLACEHOLDER_SAMPLE = "x";
const VARIABLE_GROUP_PREFIX = "variable";

export function wikiConsoleQuotes(wikiDirectory: string): WikiQuote[] {
  return readdirSync(wikiDirectory)
    .filter((name) => name.endsWith(".md"))
    .sort()
    .flatMap((page) => pageQuotes(page, readFileSync(join(wikiDirectory, page), "utf8")));
}

export function pageQuotes(page: string, markdown: string): WikiQuote[] {
  const lines = markdown.split("\n");
  const quotes: WikiQuote[] = [];
  const add = (index: number, text: string): void => {
    const message = text.startsWith(LOGGER_TAG) ? text.slice(LOGGER_TAG.length) : text;
    if (!message.startsWith(COMMAND_PREFIX) && quoteFragments(message).length > 0) quotes.push({ page, line: index + 1, text: message });
  };
  let fence: "console" | "other" | null = null;
  let quotingTable = false;
  for (const [index, line] of lines.entries()) {
    const fenceInfo = FENCE.exec(line)?.[1];
    if (fenceInfo !== undefined) {
      fence = fence === null ? (fenceInfo.trim() === CONSOLE_FENCE ? "console" : "other") : null;
      continue;
    }
    if (fence !== null) {
      if (fence === "console" && line.trim() !== "") add(index, line.trim());
      continue;
    }
    for (const span of spans(line, PRINTED_SPAN)) add(index, span);
    if (!TABLE_ROW.test(line)) {
      quotingTable = false;
      continue;
    }
    const first = firstCell(line);
    if (!TABLE_ROW.test(lines[index - 1] ?? "")) quotingTable = QUOTING_TABLE_HEADERS.has(first);
    else if (quotingTable && !TABLE_RULE.test(first)) for (const span of spans(first, CODE_SPAN)) add(index, span);
  }
  return quotes;
}

export function unlabelledFenceLines(markdown: string): number[] {
  const unlabelled: number[] = [];
  let open = false;
  for (const [index, line] of markdown.split("\n").entries()) {
    const fenceInfo = FENCE.exec(line)?.[1];
    if (fenceInfo === undefined) continue;
    if (!open && fenceInfo.trim() === "") unlabelled.push(index + 1);
    open = !open;
  }
  return unlabelled;
}

function firstCell(row: string): string {
  return (row.trim().slice(1).split("|")[0] ?? "").trim();
}

function spans(text: string, pattern: RegExp): string[] {
  return [...text.matchAll(pattern)].flatMap((match) => (match[1] === undefined ? [] : [match[1]]));
}

export function quoteFragments(quote: string): string[] {
  return quoteParts(quote)
    .filter((part) => !part.placeholder)
    .map((part) => part.text.trim())
    .filter((text) => text !== "");
}

function quoteParts(quote: string): QuotePart[] {
  return quote
    .split(PLACEHOLDER)
    .filter((text) => text !== "")
    .map((text) => ({ text, placeholder: text === OMISSION || (text.startsWith("<") && text.endsWith(">")) }));
}

function placeholderSample(text: string): string {
  return text === OMISSION ? "" : (PLACEHOLDER_SAMPLES[text] ?? DEFAULT_PLACEHOLDER_SAMPLE);
}

function sampledQuote(quote: string): SampledQuote {
  let text = "";
  const placeholders: VariableSpan[] = [];
  for (const part of quoteParts(quote)) {
    const sample = part.placeholder ? placeholderSample(part.text) : part.text;
    if (part.placeholder) placeholders.push([text.length, text.length + sample.length]);
    text += sample;
  }
  return { text, placeholders };
}

function fragmentPattern(quote: string, flags: string): RegExp {
  const source = quoteParts(quote)
    .map((part) => (part.placeholder ? (part.text === OMISSION ? ".*?" : ".+?") : escapeRegExp(part.text)))
    .join("");
  const start = WORD_EDGE_START.test(quote) ? "(?<!\\w)" : "";
  const end = WORD_EDGE_END.test(quote) ? "(?!\\w)" : "";
  return new RegExp(`${start}${source}${end}`, flags);
}

function withVariablesNamed(source: string, from: number, to: number, variables: readonly AST.Element[]): string {
  let named = "";
  let position = from;
  for (const [index, variable] of variables.entries()) {
    if (variable.end > to) break;
    named += `${source.slice(position, variable.start)}(?<${VARIABLE_GROUP_PREFIX}${index}>${variable.raw})`;
    position = variable.end;
  }
  return named + source.slice(position, to);
}

function leadingLiteral(alternative: AST.Alternative, ignoreCase: boolean): string {
  let lead = "";
  for (const element of alternative.elements) {
    if (element.type !== "Character") break;
    lead += String.fromCodePoint(element.value);
  }
  return ignoreCase ? lead.toLowerCase() : lead;
}

function linePrefixes(pattern: RegExp): LinePrefixes[] {
  const flags = `${matchingFlags(pattern)}d`;
  return topLevelAlternatives(pattern).map((alternative) => {
    const variables = alternative.elements.flatMap(variableParts);
    const patterns = alternative.elements.map((element) => {
      const source = withVariablesNamed(pattern.source, alternative.start, element.end, variables);
      return new RegExp(`^(?:${source})${TRAILING_CUT}$`, flags);
    });
    return { lead: leadingLiteral(alternative, pattern.ignoreCase), patterns };
  });
}

function withinPlaceholders(quote: SampledQuote, start: number, end: number): boolean {
  return quote.placeholders.some(([from, to]) => from <= start && end <= to);
}

function standsForExamples(match: RegExpExecArray, quote: SampledQuote): boolean {
  let variableLength = 0;
  const unmatchedGroupsIncluded: readonly (VariableSpan | undefined)[] = Object.values(match.indices?.groups ?? {});
  for (const span of unmatchedGroupsIncluded) {
    if (span === undefined) continue;
    const [start, end] = span;
    if (!withinPlaceholders(quote, start, end) && WHITESPACE.test(quote.text.slice(start, end))) return false;
    variableLength += end - start;
  }
  return match[0].length - variableLength >= variableLength;
}

export class ConsoleQuoteMatcher {
  private readonly patterns: readonly HarnessPattern[];

  constructor(patterns: readonly RegExp[]) {
    this.patterns = patterns.map((pattern) => ({
      ignoreCase: pattern.ignoreCase,
      samples: regexSamples(pattern),
      prefixes: linePrefixes(pattern),
    }));
  }

  matches(quote: string): boolean {
    const sampled = sampledQuote(quote);
    const caseSensitive = fragmentPattern(quote, "");
    const caseInsensitive = fragmentPattern(quote, "i");
    return this.patterns.some(({ ignoreCase, samples, prefixes }) => {
      const fragment = ignoreCase ? caseInsensitive : caseSensitive;
      if (samples.some((sample) => fragment.test(sample))) return true;
      const text = ignoreCase ? sampled.text.toLowerCase() : sampled.text;
      return prefixes.some(
        ({ lead, patterns }) =>
          text.startsWith(lead)
          && patterns.some((prefix) => {
            const match = prefix.exec(sampled.text);
            return match !== null && standsForExamples(match, sampled);
          }),
      );
    });
  }
}
