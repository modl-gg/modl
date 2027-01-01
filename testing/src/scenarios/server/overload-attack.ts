import { gzipSync } from "node:zlib";
import { pullIfMissing, runOneShot } from "../../lib/docker/docker";
import { CONTAINER_ASSETS_DIR } from "../../lib/paths";
import { CONTAINER_PORTS } from "../../lib/topology/compose";
import { z } from "zod";
import type { ScenarioContext } from "../framework/framework";
import { bytesOf, type Body, type Payload } from "./overload-payloads";

const IMAGE = "node:24-alpine";
const ASSETS_MOUNT = "/modl-testing";
const SCRIPT = `${ASSETS_MOUNT}/overload-attacker.mjs`;
const SMALLEST_RECEIVE_BUFFER = "net.ipv4.tcp_rmem=4096 4096 4096";
const PULL_TIMEOUT_MS = 180_000;
const TIME_TO_START_AND_STOP_MS = 45_000;
const PAYLOAD_TOO_LARGE = 413;
const TOO_MANY_REQUESTS = 429;
const OVERLOADED = 503;

const Report = z.object({
  opened: z.number(),
  mostOpen: z.number(),
  followUpBytes: z.number(),
  outcomes: z.array(z.tuple([z.number(), z.number(), z.number()])),
});

export interface RawRequest {
  method: "GET" | "POST";
  path: string;
  headers?: Readonly<Record<string, string>>;
  body?: string;
}

export interface UnreadRequest {
  label: string;
  first: string;
  then?: Body;
}

export interface Unread {
  requests: readonly UnreadRequest[];
  connections: number;
  lifeMs: number;
  durationMs: number;
}

export interface Hold {
  payloads: readonly Payload[];
  connections: number;
  networks: readonly string[];
  durationMs: number;
}

export interface Unanswered {
  opened: number;
  mostOpen: number;
  followUpBytes: number;
  firstStatuses: Record<string, Record<string, number>>;
}

export interface Tally {
  opened: number;
  mostOpen: number;
  sent: number;
  read: number;
  statuses: Record<string, number>;
  readByPath: Record<string, number>;
  missingKinds: string[];
  missingRoutes: string[];
}

export function publicNetworks(count: number, skipped = 0): string[] {
  return Array.from({ length: count }, (_, index) => {
    const number = skipped + index;
    return `81.${String(20 + Math.floor(number / 200))}.${String(1 + (number % 200))}.7`;
  });
}

export function everyKindAnswered({ firstStatuses }: Unanswered, status: number, atLeast: number): boolean {
  return Object.values(firstStatuses).every((answers) => (answers[String(status)] ?? 0) >= atLeast);
}

export function wasHandled(payload: Payload, status: number): boolean {
  return status === PAYLOAD_TOO_LARGE || wasRead(payload, status);
}

export function wasRead(payload: Payload, status: number): boolean {
  if (status === PAYLOAD_TOO_LARGE) return payload.filler === null && bytesOf(payload.body) <= payload.limitBytes;
  return ![0, TOO_MANY_REQUESTS, OVERLOADED].includes(status);
}

function absent(names: readonly string[], present: ReadonlySet<string>): string[] {
  return [...new Set(names)].filter((name) => !present.has(name));
}

function increase(counts: Record<string, number>, key: string, by: number): void {
  counts[key] = (counts[key] ?? 0) + by;
}

function encoded(body: Body): Record<string, unknown> {
  return { before: body.before.toString("base64"), unit: body.unit.toString("base64"), units: body.units, after: body.after.toString("base64") };
}

export class Attack {
  private readonly t: ScenarioContext;
  private begun: (at: number) => void = () => undefined;

  constructor(t: ScenarioContext) {
    this.t = t;
  }

  static async prepare(): Promise<void> {
    await pullIfMissing(IMAGE, PULL_TIMEOUT_MS);
  }

  async nextBegins(): Promise<number> {
    return new Promise((resolve) => {
      this.begun = resolve;
    });
  }

  head(request: RawRequest): string {
    return `${this.openHead(request)}\r\n${request.body ?? ""}`;
  }

  async hold(plan: Hold): Promise<Tally> {
    const { networks, connections, durationMs } = plan;
    const bodies = plan.payloads.map((payload) => ({
      head: this.openHead({
        method: "POST",
        path: payload.path,
        headers: {
          "Content-Type": payload.contentType,
          ...(payload.declaredBytes === null ? { "Transfer-Encoding": "chunked" } : { "Content-Length": String(payload.declaredBytes) }),
        },
      }),
      body: encoded(payload.body),
      filler: payload.filler?.toString("base64") ?? null,
      chunked: payload.declaredBytes === null,
    }));
    const { opened, mostOpen, outcomes } = Report.parse(await this.launch({ bodies, networks, connections, durationMs }, durationMs));
    const tally: Tally = { opened, mostOpen, sent: 0, read: 0, statuses: {}, readByPath: {}, missingKinds: [], missingRoutes: [] };
    const handledKinds = new Set<string>();
    for (const [index, status, count] of outcomes) {
      const payload = plan.payloads[index];
      if (payload === undefined) throw new Error(`the attacker reported the unknown payload ${String(index)}`);
      tally.sent += count;
      increase(tally.statuses, String(status), count);
      if (wasHandled(payload, status)) handledKinds.add(payload.kind);
      if (!wasRead(payload, status)) continue;
      tally.read += count;
      increase(tally.readByPath, payload.path, count);
    }
    tally.missingKinds = absent(plan.payloads.map(({ kind }) => kind), handledKinds);
    tally.missingRoutes = absent(plan.payloads.map(({ path }) => path), new Set(Object.keys(tally.readByPath)));
    return tally;
  }

  async withoutReading(plan: Unread): Promise<Unanswered> {
    const { connections, lifeMs, durationMs } = plan;
    const requests = plan.requests.map(({ first, then }) => ({ first: Buffer.from(first).toString("base64"), then: then === undefined ? null : encoded(then) }));
    const { opened, mostOpen, followUpBytes, outcomes } = Report.parse(await this.launch({ requests, connections, lifeMs, durationMs }, durationMs));
    const firstStatuses: Unanswered["firstStatuses"] = Object.fromEntries(plan.requests.map(({ label }) => [label, {}]));
    for (const [index, status, count] of outcomes) {
      const answers = firstStatuses[plan.requests[index]?.label ?? ""];
      if (answers === undefined) throw new Error(`the attacker reported the unknown request ${String(index)}`);
      increase(answers, String(status), count);
    }
    return { opened, mostOpen, followUpBytes, firstStatuses };
  }

  private openHead(request: RawRequest): string {
    const headers = { Host: new URL(this.t.instance.baseUrl).host, ...request.headers };
    const lines = Object.entries(headers).map(([name, value]) => `${name}: ${value}`);
    return [`${request.method} ${request.path} HTTP/1.1`, ...lines, ""].join("\r\n");
  }

  private async launch(plan: Record<string, unknown>, durationMs: number): Promise<unknown> {
    const target = { host: this.t.coreServer, port: CONTAINER_PORTS.http };
    const { stdout } = await runOneShot({
      image: IMAGE,
      user: "node",
      workdir: "/",
      volumes: [`${CONTAINER_ASSETS_DIR}:${ASSETS_MOUNT}:ro`],
      network: `${this.t.env.state.project}_default`,
      sysctls: [SMALLEST_RECEIVE_BUFFER],
      command: ["node", SCRIPT, gzipSync(JSON.stringify({ target, ...plan })).toString("base64")],
      timeoutMs: durationMs + TIME_TO_START_AND_STOP_MS,
      onOutput: () => this.begun(Date.now()),
    });
    return JSON.parse(stdout);
  }
}
