import { readFileSync } from "node:fs";
import { join } from "node:path";
import { REPO_ROOT } from "../../lib/paths";

const TUNNEL_SUPERVISION_FILE = join(REPO_ROOT, "backend", "src", "test", "resources", "gg", "modl", "backend", "tunnel", "cloudflared", "tunnel-supervision.txt");
const LINE = /^([a-z-]+) (\S+)$/;

function readTunnelSupervision(): ReadonlyMap<string, string> {
  const values = new Map<string, string>();
  for (const line of readFileSync(TUNNEL_SUPERVISION_FILE, "utf8").split("\n")) {
    if (line === "") continue;
    const match = LINE.exec(line);
    if (match?.[1] === undefined || match[2] === undefined) throw new Error(`${TUNNEL_SUPERVISION_FILE} has a malformed line: ${line}`);
    values.set(match[1], match[2]);
  }
  return values;
}

const VALUES = readTunnelSupervision();

function value(name: string): string {
  const found = VALUES.get(name);
  if (found === undefined) throw new Error(`${TUNNEL_SUPERVISION_FILE} has no ${name}`);
  return found;
}

function seconds(name: string): number {
  const found = Number(value(name));
  if (!Number.isInteger(found) || found <= 0) throw new Error(`${TUNNEL_SUPERVISION_FILE} has no whole number of seconds for ${name}`);
  return found;
}

export const TUNNEL_CONFIG_FILE = value("config-file");
export const TUNNEL_PID_FILE = value("pid-file");
export const TUNNEL_LONGEST_RETRY_MS = seconds("longest-retry-seconds") * 1000;
