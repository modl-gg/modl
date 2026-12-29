import { Rcon } from "rcon-client";
import { execInContainer } from "../docker/docker";
import { ContainerLog, type LogMark } from "./logs";
import type { EnvironmentState, ServerState } from "../environment/state";
import { errorMessage, plainText, sleep } from "../util";

export const CONTAINER_CONSOLE_SCRIPT = "/modl-testing/console.sh";

const RCON_TIMEOUT_MS = 10_000;
const RCON_CONNECT_ATTEMPTS = 3;
const RCON_RETRY_MS = 500;
const QUIET_POLL_MS = 300;
const ANSWER_POLL_MS = 100;
const QUIET_SETTLE_MS = 1500;
const QUIET_TIMEOUT_MS = 8000;

export interface QuietRule {
  timeoutMs?: number | undefined;
  settleMs?: number | undefined;
  about?: RegExp | undefined;
  until?: RegExp | undefined;
}

export interface ConsoleRunOptions extends QuietRule {
  expect?: RegExp | undefined;
}

export interface ConsoleResult {
  server: string;
  command: string;
  since: LogMark;
  lines: string[];
  matched: string | null;
}

function linesAbout(lines: readonly string[], about: RegExp | undefined): string[] {
  return lines.filter((line) => about === undefined || about.test(line));
}

export async function untilQuiet(printed: () => Promise<readonly string[]>, rule: QuietRule): Promise<string | null> {
  const { until, about, settleMs = QUIET_SETTLE_MS, timeoutMs = QUIET_TIMEOUT_MS } = rule;
  const deadline = Date.now() + timeoutMs;
  let count = 0;
  let lastGrowth = Date.now();
  while (Date.now() < deadline && (count === 0 || Date.now() - lastGrowth < settleMs)) {
    await sleep(until === undefined ? QUIET_POLL_MS : ANSWER_POLL_MS);
    const lines = await printed();
    const answer = until === undefined ? undefined : lines.find((line) => until.test(line));
    if (answer !== undefined) return answer;
    const next = linesAbout(lines, about).length;
    if (next !== count) lastGrowth = Date.now();
    count = next;
  }
  return null;
}

export class ServerConsole {
  readonly log: ContainerLog;
  private readonly server: ServerState;
  private readonly rconPassword: string;

  constructor(server: ServerState, rconPassword: string) {
    this.server = server;
    this.rconPassword = rconPassword;
    this.log = new ContainerLog(server.name, server.container);
  }

  get name(): string {
    return this.server.name;
  }

  async send(command: string): Promise<void> {
    if (!this.server.hasConsole) throw new Error(`${this.server.name} has no console`);
    await execInContainer(this.server.container, ["/bin/sh", CONTAINER_CONSOLE_SCRIPT, command.replace(/^\//, "")]);
  }

  async run(command: string, options: ConsoleRunOptions = {}): Promise<ConsoleResult> {
    const since = await this.log.mark();
    await this.send(command);
    return options.expect
      ? this.collectUntilMatch(command, since, options.expect, options.timeoutMs ?? 20_000)
      : this.collectUntilQuiet(command, since, options);
  }

  private async collectUntilMatch(command: string, since: LogMark, expect: RegExp, timeoutMs: number): Promise<ConsoleResult> {
    const hit = await this.log.untilFound(since, timeoutMs, (fresh) => fresh.find((line) => expect.test(line.text)) ?? null);
    return { server: this.server.name, command, since, lines: await this.log.text(since), matched: hit?.text ?? null };
  }

  private async collectUntilQuiet(command: string, since: LogMark, rule: QuietRule): Promise<ConsoleResult> {
    const matched = await untilQuiet(async () => this.log.printedSoFar(since), rule);
    return { server: this.server.name, command, since, lines: linesAbout(await this.log.text(since), rule.about), matched };
  }

  private async connectRcon(port: number): Promise<Rcon> {
    for (let attempt = 1; ; attempt += 1) {
      try {
        return await Rcon.connect({
          host: "127.0.0.1",
          port,
          password: this.rconPassword,
          connectTimeout: RCON_TIMEOUT_MS,
          timeout: RCON_TIMEOUT_MS,
          reconnect: false,
        });
      } catch (error) {
        if (attempt === RCON_CONNECT_ATTEMPTS) throw error;
        await sleep(RCON_RETRY_MS);
      }
    }
  }

  async rcon(command: string): Promise<string> {
    if (this.server.rconPort === null) throw new Error(`${this.server.name} has no RCON (only Paper servers do)`);
    const client = await this.connectRcon(this.server.rconPort);
    try {
      return plainText(await client.send(command.replace(/^\//, ""))).trim();
    } finally {
      await client.end();
    }
  }

  async waitForRcon(timeoutMs: number): Promise<void> {
    const deadline = Date.now() + timeoutMs;
    let lastError = "";
    while (Date.now() < deadline) {
      try {
        await this.rcon("list");
        return;
      } catch (error) {
        lastError = errorMessage(error);
        await sleep(500);
      }
    }
    throw new Error(`RCON on ${this.server.name} did not answer within ${timeoutMs}ms: ${lastError}`);
  }
}

export function consoleFor(state: EnvironmentState, server: ServerState): ServerConsole {
  return new ServerConsole(server, state.rconPassword);
}
