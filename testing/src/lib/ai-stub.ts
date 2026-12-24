import { z } from "zod";
import { containerLogs, removeSidecar, startSidecar } from "./docker";
import { CONTAINER_ASSETS_DIR } from "./paths";
import { randomSecret, sleep } from "./util";

export const TRANSCRIPTION_ROUTE = "/v1/audio/transcriptions";
export const PROBE_TRANSCRIPTION_MODEL = "stub-whisper-probe";
export const PROBE_TRANSCRIPT = "modl voice test banana seven";

export const AI_STUB_PROVIDER = "custom";
export const AI_STUB_KEY_PREFIX = "sk-modl-testing-";

const IMAGE = "node:24-alpine";
const ALIAS = "ai-stub";
const PORT = 8089;
const ASSETS_MOUNT = "/modl-testing";
const READY_LINE = "ai-stub listening";
const READY_TIMEOUT_MS = 30_000;

const STUB_REQUEST = z.object({
  stub: z.literal("ai"),
  path: z.string(),
  model: z.string().nullable(),
  contentType: z.string().nullable(),
  audioBytes: z.number(),
  authPresent: z.boolean(),
  authMatches: z.boolean(),
  responseFormat: z.string().nullable(),
  tokenField: z.string().nullable(),
  maxTokens: z.number().nullable(),
  samplingFields: z.array(z.string()),
});

export interface StubModels {
  readonly model: string;
  readonly liveModel?: string;
}

export type StubRequest = z.infer<typeof STUB_REQUEST>;

function parseRequest(line: string): StubRequest[] {
  const start = line.indexOf('{"stub":"ai"');
  if (start < 0) return [];
  const value: unknown = JSON.parse(line.slice(start));
  return [STUB_REQUEST.parse(value)];
}

function stubContainer(project: string): string {
  return `${project}-${ALIAS}`;
}

export class AiStub {
  readonly key: string;
  readonly origin = `http://${ALIAS}:${PORT}`;
  readonly baseUrl = `http://${ALIAS}:${PORT}/v1`;
  private readonly container: string;

  private constructor(key: string, container: string) {
    this.key = key;
    this.container = container;
  }

  static async start(project: string): Promise<AiStub> {
    const stub = new AiStub(`${AI_STUB_KEY_PREFIX}${randomSecret()}`, stubContainer(project));
    await startSidecar({
      name: stub.container,
      image: IMAGE,
      network: `${project}_default`,
      alias: ALIAS,
      user: "node",
      volumes: [`${CONTAINER_ASSETS_DIR}:${ASSETS_MOUNT}:ro`],
      environment: { AI_STUB_KEY: stub.key },
      command: ["node", `${ASSETS_MOUNT}/ai-stub.mjs`],
    });
    await stub.awaitReady();
    return stub;
  }

  static async stop(project: string): Promise<void> {
    await removeSidecar(stubContainer(project));
  }

  connection(models: StubModels): object {
    return { baseUrl: this.baseUrl, apiKey: this.key, ...models, activate: true };
  }

  async requests(): Promise<StubRequest[]> {
    return (await containerLogs(this.container)).split("\n").flatMap(parseRequest);
  }

  async transcriptions(): Promise<StubRequest[]> {
    return (await this.requests()).filter((request) => request.path === TRANSCRIPTION_ROUTE);
  }

  private async awaitReady(): Promise<void> {
    const deadline = Date.now() + READY_TIMEOUT_MS;
    while (Date.now() < deadline) {
      if ((await containerLogs(this.container)).includes(READY_LINE)) return;
      await sleep(500);
    }
    throw new Error(`${this.container} did not start listening within ${READY_TIMEOUT_MS}ms`);
  }
}
