import { existsSync, readdirSync, realpathSync, rmSync } from "node:fs";
import { join } from "node:path";
import { runningMountSources } from "../docker/docker";
import { BUNDLER_DIR, SOURCE_DIR } from "../paths";
import { publishOnce } from "./published-directory";
import { sourceDigest } from "../util";

const INSTALL_PROCEDURE_SOURCES: readonly string[] = ["paper.ts", "fabric.ts", "forge-servers.ts", "published-directory.ts", "server-installs.ts"].map((file) => join(SOURCE_DIR, "lib", "server", file));

let procedureDigest: string | null = null;

function installProcedureDigest(): string {
  procedureDigest ??= sourceDigest(INSTALL_PROCEDURE_SOURCES).slice(0, 12);
  return procedureDigest;
}

export function serverInstallDir(name: string): string {
  return join(BUNDLER_DIR, `${name}-${installProcedureDigest()}`);
}

function overlaps(path: string, mount: string): boolean {
  return path === mount || path.startsWith(`${mount}/`) || mount.startsWith(`${path}/`);
}

export function staleInstalls(installRoot: string, entries: readonly string[], digest: string, mountSources: readonly string[]): string[] {
  return entries.filter((entry) => {
    if (entry.startsWith(".") || entry.endsWith(`-${digest}`)) return false;
    const path = join(installRoot, entry);
    return !mountSources.some((mount) => overlaps(path, mount));
  });
}

async function sweepOtherProcedures(): Promise<void> {
  if (!existsSync(BUNDLER_DIR)) return;
  const mountSources = await runningMountSources();
  if (mountSources === null) return;
  const installRoot = realpathSync(BUNDLER_DIR);
  const resolvedSources = [...mountSources, ...mountSources.filter((source) => existsSync(source)).map((source) => realpathSync(source))];
  for (const entry of staleInstalls(installRoot, readdirSync(installRoot), installProcedureDigest(), resolvedSources)) {
    rmSync(join(installRoot, entry), { recursive: true, force: true });
  }
}

export async function publishServerInstall(name: string, build: (staging: string) => Promise<void>): Promise<string> {
  const target = serverInstallDir(name);
  await sweepOtherProcedures();
  await publishOnce(target, build);
  return target;
}
