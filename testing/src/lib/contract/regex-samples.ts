import { RegExpParser, type AST } from "@eslint-community/regexpp";

const SAMPLE_LIMIT = 4096;
const CHARACTER_CANDIDATES = ["x", "1", "a", "A", " ", "-", ".", "_", "/", ":"] as const;
const MATCHING_IRRELEVANT_FLAGS = /[dgy]/g;

export function matchingFlags(pattern: RegExp): string {
  return pattern.flags.replace(MATCHING_IRRELEVANT_FLAGS, "");
}

export function topLevelAlternatives(pattern: RegExp): AST.Alternative[] {
  return new RegExpParser().parsePattern(pattern.source, 0, pattern.source.length, { unicode: pattern.unicode, unicodeSets: pattern.flags.includes("v") }).alternatives;
}

export function regexSamples(pattern: RegExp): string[] {
  return alternativesSamples(topLevelAlternatives(pattern), matchingFlags(pattern));
}

export function literalRuns(pattern: RegExp): string[] {
  return topLevelAlternatives(pattern).flatMap((alternative) => sequenceRuns(alternative.elements));
}

function sequenceRuns(elements: readonly AST.Element[]): string[] {
  const runs: string[] = [];
  let run = "";
  const endRun = () => {
    if (run !== "") runs.push(run);
    run = "";
  };
  for (const element of elements) {
    if (element.type === "Assertion") continue;
    if (element.type === "Character") {
      run += String.fromCodePoint(element.value);
      continue;
    }
    endRun();
    runs.push(...nestedRuns(element));
  }
  endRun();
  return runs;
}

function nestedRuns(element: Exclude<AST.Element, AST.Character | AST.Assertion>): string[] {
  switch (element.type) {
    case "Backreference":
    case "CharacterClass":
    case "CharacterSet":
    case "ExpressionCharacterClass":
      return [];
    case "CapturingGroup":
    case "Group":
      return element.alternatives.flatMap((alternative) => sequenceRuns(alternative.elements));
    case "Quantifier":
      return sequenceRuns([element.element]);
  }
}

export function variableParts(element: AST.Element): AST.Element[] {
  switch (element.type) {
    case "Assertion":
    case "Character":
      return [];
    case "Backreference":
    case "CharacterClass":
    case "CharacterSet":
    case "ExpressionCharacterClass":
      return [element];
    case "CapturingGroup":
    case "Group":
      return element.alternatives.flatMap((alternative) => alternative.elements.flatMap(variableParts));
    case "Quantifier":
      return element.max > 1 ? [element] : variableParts(element.element);
  }
}

function alternativesSamples(alternatives: readonly AST.Alternative[], flags: string): string[] {
  return alternatives.flatMap((alternative) => sequenceSamples(alternative.elements, flags)).slice(0, SAMPLE_LIMIT);
}

function sequenceSamples(elements: readonly AST.Element[], flags: string): string[] {
  let samples = [""];
  for (const element of elements) {
    const continuations = elementSamples(element, flags);
    samples = samples.flatMap((prefix) => continuations.map((continuation) => prefix + continuation)).slice(0, SAMPLE_LIMIT);
  }
  return samples;
}

function elementSamples(element: AST.Element, flags: string): string[] {
  switch (element.type) {
    case "Assertion":
      return [""];
    case "Backreference":
      throw new Error(`Backreferences are not supported: ${element.raw}`);
    case "Character":
      return [String.fromCodePoint(element.value)];
    case "CharacterClass":
    case "CharacterSet":
    case "ExpressionCharacterClass":
      return [characterMatching(element.raw, flags)];
    case "CapturingGroup":
    case "Group":
      return alternativesSamples(element.alternatives, flags);
    case "Quantifier":
      return quantifiedSamples(element, flags);
  }
}

function quantifiedSamples(quantifier: AST.Quantifier, flags: string): string[] {
  const repeated = elementSamples(quantifier.element, flags).map((sample) => sample.repeat(Math.max(quantifier.min, 1)));
  return quantifier.min === 0 ? ["", ...repeated] : repeated;
}

function characterMatching(raw: string, flags: string): string {
  const matcher = new RegExp(`^(?:${raw})$`, flags);
  const found = CHARACTER_CANDIDATES.find((candidate) => matcher.test(candidate));
  if (found === undefined) throw new Error(`No sample character matches ${raw}`);
  return found;
}
