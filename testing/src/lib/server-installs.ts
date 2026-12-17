import { createHash } from "node:crypto";
import { existsSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { BUNDLER_DIR, SOURCE_DIR } from "./paths";
import { publishOnce } from "./published-directory";

const INSTALL_PROCEDURE_SOURCES: readonly string[] = ["paper.ts", "fabric.ts", "published-directory.ts", "server-installs.ts"].map((file) => join(SOURCE_DIR, "lib", file));

let procedureDigest: string | null = null;

function installProcedureDigest(): string {
  if (procedureDigest !== null) return procedureDigest;
  const hash = createHash("sha256");
  for (const source of INSTALL_PROCEDURE_SOURCES) hash.update(readFileSync(source));
  procedureDigest = hash.digest("hex").slice(0, 12);
  return procedureDigest;
}

export function serverInstallDir(name: string): string {
  return join(BUNDLER_DIR, `${name}-${installProcedureDigest()}`);
}

function sweepOtherProcedures(): void {
  if (!existsSync(BUNDLER_DIR)) return;
  const current = `-${installProcedureDigest()}`;
  for (const entry of readdirSync(BUNDLER_DIR)) {
    if (!entry.startsWith(".") && !entry.endsWith(current)) rmSync(join(BUNDLER_DIR, entry), { recursive: true, force: true });
  }
}

export async function publishServerInstall(name: string, build: (staging: string) => Promise<void>): Promise<string> {
  const target = serverInstallDir(name);
  sweepOtherProcedures();
  await publishOnce(target, build);
  return target;
}
