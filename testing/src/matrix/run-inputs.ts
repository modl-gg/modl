import { createHash } from "node:crypto";
import { stat } from "node:fs/promises";
import { join } from "node:path";
import { trackedAndNewFiles } from "../lib/git";
import type { Logger } from "../lib/log";
import { MOD_LOADERS } from "../lib/server/mod-targets";
import { HARNESS_ROOT, LITEBANS_FIXTURE_JAR, REPO_ROOT } from "../lib/paths";
import { embeddedArchivePath, modJarPath, pluginJarPath, serverJarPath } from "../lib/product";
import { settings } from "../lib/settings";
import { errnoCode, errorMessage, sha256OfFile } from "../lib/util";

const FILES_AT_ONCE = 32;
const NOT_AN_INPUT: readonly RegExp[] = [/\.md$/, /\.test\.ts$/, /^(?:listings|wiki)\//];
const NO_FILE_CODES: readonly (string | undefined)[] = ["ENOENT", "ENOTDIR", "EISDIR"];

export type FingerprintReader = () => Promise<string>;

export function isRunInput(repositoryPath: string): boolean {
  return !NOT_AN_INPUT.some((pattern) => pattern.test(repositoryPath));
}

export class FileDigests {
  private readonly known = new Map<string, string>();

  async digestOf(file: string): Promise<string> {
    try {
      const { ino, size, mtimeMs, ctimeMs } = await stat(file);
      const version = [file, ino, size, mtimeMs, ctimeMs].join("\0");
      const digest = this.known.get(version) ?? (await sha256OfFile(file));
      this.known.set(version, digest);
      return digest;
    } catch (error) {
      if (NO_FILE_CODES.includes(errnoCode(error))) return "no file";
      throw error;
    }
  }
}

export async function fingerprintOf(files: readonly string[], facts: string, digests = new FileDigests()): Promise<string> {
  const fingerprint = createHash("sha256").update(facts);
  for (let start = 0; start < files.length; start += FILES_AT_ONCE) {
    const entries = await Promise.all(files.slice(start, start + FILES_AT_ONCE).map(async (file) => `\0${file}\0${await digests.digestOf(file)}`));
    for (const entry of entries) fingerprint.update(entry);
  }
  return fingerprint.digest("hex");
}

function inputFiles(): string[] {
  const built = [pluginJarPath(), embeddedArchivePath(), serverJarPath(), ...MOD_LOADERS.map(modJarPath), LITEBANS_FIXTURE_JAR];
  const sources = [REPO_ROOT, HARNESS_ROOT].flatMap((root) => trackedAndNewFiles(root).filter(isRunInput).map((path) => join(root, path)));
  return [...new Set([...built, ...sources])].sort();
}

function fingerprintReader(): FingerprintReader {
  const digests = new FileDigests();
  return async () => fingerprintOf(inputFiles(), JSON.stringify({ ...settings(), cpuBudget: null, logLevel: null }), digests);
}

export class RunInputs {
  readonly fingerprint: string | null;
  private readonly read: FingerprintReader;
  private readonly logger: Logger;
  private trusted: boolean;

  private constructor(fingerprint: string | null, read: FingerprintReader, logger: Logger) {
    this.fingerprint = fingerprint;
    this.read = read;
    this.logger = logger;
    this.trusted = fingerprint !== null;
  }

  static async capture(logger: Logger, read: FingerprintReader = fingerprintReader()): Promise<RunInputs> {
    try {
      return new RunInputs(await read(), read, logger);
    } catch (error) {
      logger.warn(`could not read what this run tests, so its passes do not count for --continue or --failed: ${errorMessage(error)}`);
      return new RunInputs(null, read, logger);
    }
  }

  async unchanged(): Promise<boolean> {
    if (this.trusted) {
      const problem = await this.problem();
      if (problem !== null) this.distrust(problem);
    }
    return this.trusted;
  }

  private async problem(): Promise<string | null> {
    try {
      return (await this.read()) === this.fingerprint ? null : "the code, the built files, or the settings changed while the matrix ran";
    } catch (error) {
      return `could not read what this run tests: ${errorMessage(error)}`;
    }
  }

  private distrust(problem: string): void {
    if (!this.trusted) return;
    this.trusted = false;
    this.logger.warn(`${problem}; passes from here on do not count for --continue or --failed`);
  }
}
