import type { FlagTable } from "./cli-args";

const UP_FLAGS = {
  "fresh": "boolean",
  "without-proxy-packetevents": "boolean",
  "defer-setup": "boolean",
  "update-fixture": "boolean",
  "real-client": "boolean",
  "admin-email": "value",
  "backend": "value",
  "line": "value",
  "java": "value",
  "fabric-loader": "value",
  "voice": "value",
} as const satisfies FlagTable;

const COMMAND_FLAGS: Readonly<Record<string, FlagTable>> = {
  up: UP_FLAGS,
  scenario: { ...UP_FLAGS, "down": "boolean", "claim": "boolean", "retry-failed": "boolean", "up": "value" },
  down: { "keep-data": "boolean" },
  cmd: { server: "value", expect: "value", timeout: "value" },
  logs: { "since-mark": "boolean", "tail": "value", "grep": "value", "level": "value" },
  api: { auth: "value" },
  matrix: { plan: "boolean", tier: "value", only: "value", lines: "value", failed: "boolean", continue: "boolean", lanes: "value", memory: "value" },
  errors: { "since-mark": "boolean" },
  audit: { "since-mark": "boolean" },
  "setup-code": { file: "boolean" },
};

export function flagsOf(command: string | undefined): FlagTable {
  const own = command !== undefined && Object.hasOwn(COMMAND_FLAGS, command) ? COMMAND_FLAGS[command] : undefined;
  return { ...own, help: "boolean" };
}
