import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { REPO_ROOT } from "./paths";
import { escapeRegExp } from "./util";

const STRING_CONCATENATION = /"\s*\+\s*"/g;
const COLOR_CODE = /&[0-9a-fk-or]/g;
const COMMAND_NAME = /\{command_([a-z_]+)\}/g;
const SOURCE_ROOTS = ["backend", "minecraft", "libs", "build-logic"] as const;
const MAIN_SOURCES = /\/src\/main\/|\/platforms\/\w+\/(?:shared|families\/[\w-]+)\/java\//;
const PROTO_SOURCES = "proto/proto";
const SKIPPED_DIRECTORIES: ReadonlySet<string> = new Set(["build", "node_modules", ".gradle", "bin", "out"]);
const SOURCE_EXTENSIONS = [".java", ".kt", ".yml", ".yaml", ".properties", ".txt", ".json", ".proto"] as const;

export function normalizedSource(text: string): string {
  return text.replace(STRING_CONCATENATION, "").replace(COLOR_CODE, "").replace(COMMAND_NAME, "$1").replaceAll('\\"', '"').replaceAll("''", "'");
}

function sourceFiles(directory: string, admitted: (path: string) => boolean): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) return SKIPPED_DIRECTORIES.has(entry.name) && !MAIN_SOURCES.test(path) ? [] : sourceFiles(path, admitted);
    return entry.isFile() && SOURCE_EXTENSIONS.some((extension) => entry.name.endsWith(extension)) && admitted(path) ? [path] : [];
  });
}

export const PRODUCT_SOURCES: ReadonlyMap<string, string> = new Map(
  [
    ...SOURCE_ROOTS.flatMap((root) => sourceFiles(join(REPO_ROOT, root), (path) => MAIN_SOURCES.test(path))),
    ...sourceFiles(join(REPO_ROOT, PROTO_SOURCES), () => true),
  ].map((path) => [relative(REPO_ROOT, path), normalizedSource(readFileSync(path, "utf8"))]),
);

export function printingSources(pieces: readonly string[]): string[] {
  return [...PRODUCT_SOURCES].filter(([, text]) => pieces.every((piece) => text.includes(piece))).map(([path]) => path);
}

export function constant(path: string, name: string): string {
  const match = new RegExp(`\\b${escapeRegExp(name)}\\s*=\\s*"((?:[^"\\\\]|\\\\.)*)";`).exec(readFileSync(path, "utf8"));
  if (match?.[1] === undefined) throw new Error(`${path} has no constant ${name}`);
  return match[1];
}
