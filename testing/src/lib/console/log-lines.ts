import { carriesSectionSign, plainText } from "../util";

export interface LogLine {
  ts: string;
  key: bigint;
  text: string;
  sectionSign: boolean;
}

const DOCKER_TIMESTAMP = /^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?Z$/;

export function timestampKey(ts: string): bigint {
  const [, wholeSeconds, fraction = ""] = DOCKER_TIMESTAMP.exec(ts) ?? [];
  if (wholeSeconds === undefined) return -1n;
  const seconds = BigInt(Math.floor(Date.parse(`${wholeSeconds}Z`) / 1000));
  const nanos = BigInt(fraction.padEnd(9, "0"));
  return seconds * 1_000_000_000n + nanos;
}

function visibleConsoleText(printed: string): string {
  const line = plainText(printed).replace(/\r$/, "");
  return line.slice(line.lastIndexOf("\r") + 1);
}

export function parseLine(raw: string): LogLine | null {
  const separator = raw.indexOf(" ");
  if (separator <= 0) return null;
  const ts = raw.slice(0, separator);
  if (!DOCKER_TIMESTAMP.test(ts)) return null;
  const printed = raw.slice(separator + 1);
  return { ts, key: timestampKey(ts), text: visibleConsoleText(printed), sectionSign: carriesSectionSign(printed) };
}

export function chronological(left: LogLine, right: LogLine): number {
  return left.key < right.key ? -1 : left.key > right.key ? 1 : 0;
}

export function parseOutput(output: string): LogLine[] {
  return output
    .split("\n")
    .map(parseLine)
    .filter((line): line is LogLine => line !== null)
    .sort(chronological);
}
