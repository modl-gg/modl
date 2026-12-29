import assert from "node:assert/strict";
import test from "node:test";
import { parse } from "yaml";
import { z } from "zod";
import { settings } from "../settings";
import { NO_INSTANCE_CREDENTIALS, type EnvironmentState } from "../environment/state";
import { upOptions } from "../environment/up-request";
import { renderBackendOverride } from "./remote";

const MODL_TAGS = ["!reset", "!override"].map((tag) => ({ tag, collection: "seq" as const, resolve: (value: unknown) => value }));

const OVERRIDE = z.object({
  services: z.object({
    modl: z.object({
      cpus: z.number().optional(),
      mem_limit: z.string(),
      memswap_limit: z.string(),
      environment: z.record(z.string(), z.string()),
    }),
  }),
});

function composeState(cpus: number | null): EnvironmentState {
  return {
    topology: "remote",
    project: "modl-testing-remote",
    composeFile: "/tmp/modl/compose.yml",
    options: upOptions({ topology: "remote", backend: "compose" }),
    createdAt: "",
    bootedAt: null,
    entryServer: "paper",
    coreServer: "paper",
    dataServer: "backend",
    rconPassword: "",
    forwardingSecret: "",
    pluginJar: "",
    modJar: null,
    serverJar: null,
    servers: {
      backend: {
        name: "backend",
        kind: "backend",
        role: "backend",
        service: "modl",
        container: "modl-testing-remote-backend",
        dataDir: "/tmp/modl/backend",
        dataMount: "docker-volume",
        gamePort: null,
        rconPort: null,
        httpPort: 18125,
        voicePort: null,
        hasConsole: false,
        cpus,
      },
    },
    instance: { ...NO_INSTANCE_CREDENTIALS, baseUrl: "http://127.0.0.1:18125", noticeServer: "backend", ownerEmail: "owner@modl.test", presetAdmin: false },
    memberDetection: [],
    connectPending: false,
    helperCpus: {},
    restartOwed: {},
  };
}

function backendService(cpus: number | null): z.infer<typeof OVERRIDE>["services"]["modl"] {
  const parsed: unknown = parse(renderBackendOverride(composeState(cpus)), { customTags: MODL_TAGS });
  return OVERRIDE.parse(parsed).services.modl;
}

await test("the compose backend runs with the heap and memory the plan counts for it", () => {
  const { backendHeapMb } = settings();
  const service = backendService(null);
  assert.equal(service.environment["JAVA_TOOL_OPTIONS"], `-Xmx${String(backendHeapMb)}M`);
  assert.equal(service.mem_limit, `${String(backendHeapMb + 512)}m`);
  assert.equal(service.memswap_limit, service.mem_limit);
  assert.equal(service.cpus, undefined);
});

await test("the compose backend gets its share of the CPU budget", () => {
  assert.equal(backendService(1.5).cpus, 1.5);
});
