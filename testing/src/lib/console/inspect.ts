import { auditConsole, type ConsoleAudit, type ConsoleProblem } from "./console-policy";
import type { Environment } from "../environment/environment";
import { entryText } from "./log-entries";
import { LOG_START, loadMarks, saveMarks, type LogMark } from "./logs";

export interface LogQuery {
  server: string;
  tail?: number | undefined;
  grep?: string | undefined;
  sinceMark?: boolean | undefined;
  level?: "warn" | "error" | undefined;
}

const WARN_OR_WORSE = new Set(["WARN", "ERROR", "FATAL"]);
const ERROR_OR_WORSE = new Set(["ERROR", "FATAL"]);

function sinceFor(server: string, sinceMark: boolean | undefined): LogMark {
  return sinceMark ? (loadMarks()[server] ?? LOG_START) : LOG_START;
}

export async function queryLogs(environment: Environment, query: LogQuery): Promise<string[]> {
  let entries = await environment.entries(query.server, sinceFor(query.server, query.sinceMark));
  if (query.level) {
    const accepted = query.level === "error" ? ERROR_OR_WORSE : WARN_OR_WORSE;
    entries = entries.filter((entry) => accepted.has(entry.level));
  }
  if (query.grep) {
    const pattern = new RegExp(query.grep, "i");
    entries = entries.filter((entry) => pattern.test(entryText(entry)));
  }
  return entries.flatMap((entry) => entry.lines).slice(-(query.tail ?? 80));
}

export async function markLogs(environment: Environment): Promise<Record<string, LogMark>> {
  const marks = await environment.markAll();
  saveMarks(marks);
  return marks;
}

function selected(environment: Environment, servers: readonly string[]): string[] {
  return servers.length > 0 ? [...servers] : environment.serverNames();
}

export async function consoleErrors(environment: Environment, servers: readonly string[], sinceMark: boolean): Promise<ConsoleProblem[]> {
  const names = selected(environment, servers);
  const since = Object.fromEntries(names.map((name) => [name, sinceFor(name, sinceMark)]));
  return (await environment.problems(since)).filter((problem) => names.includes(problem.server));
}

export async function consoleAudits(environment: Environment, servers: readonly string[], sinceMark: boolean): Promise<Record<string, ConsoleAudit>> {
  const names = selected(environment, servers);
  const leaks = await environment.leakIndex();
  const audits = await Promise.all(
    names.map(async (name) => [name, auditConsole(name, await environment.entries(name, sinceFor(name, sinceMark)), leaks)] as const),
  );
  return Object.fromEntries(audits);
}
