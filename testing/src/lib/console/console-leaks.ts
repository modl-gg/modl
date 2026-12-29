import { createHash } from "node:crypto";
import { join } from "node:path";
import { walkJar, walkJarBytes, type JarVisitor } from "../jar";
import { CACHE_DIR } from "../paths";
import { REPORT_RETENTION_MS, removeOlderThan } from "../retention";
import { z } from "zod";
import { readJson, sha256OfFile, writeJson } from "../util";

const SERVER_PAYLOAD = /^lib\/[^/]+\.jar$/;
const NESTED_LIBRARY = /^META-INF\/(?:libraries|versions)\/.+\.jar$/;
const CLASS_FILE = /^((?:[a-z_][\w$]*\/)+)[^/]+\.class$/;
const PACKAGE_REFERENCE = /\b[a-z_][a-z0-9_]*(?:\.[a-z_][a-z0-9_]*)+/g;
const INDEX_VERSION = 6;
const JARS_AT_ONCE = 4;

export interface LeakIndex {
  packages: ReadonlySet<string>;
  jars: { read: number; cached: number };
}

function packageName(entryName: string): string | null {
  const directory = CLASS_FILE.exec(entryName)?.[1];
  if (!directory) return null;
  const segments = directory.split("/").filter(Boolean);
  if (segments.length < 2) return null;
  return segments.join(".");
}

function classesInto(target: Set<string>): JarVisitor {
  return {
    wants: (name) => CLASS_FILE.test(name),
    visit: (name) => {
      const found = packageName(name);
      if (found) target.add(found);
    },
  };
}

function nestedJars(pattern: RegExp, inner: JarVisitor): JarVisitor {
  return {
    wants: (name) => pattern.test(name),
    visit: async (name, read) => walkJarBytes(await read(), name, inner),
  };
}

function either(first: JarVisitor, second: JarVisitor): JarVisitor {
  return {
    wants: (name) => first.wants(name) || second.wants(name),
    visit: async (name, read) => (first.wants(name) ? first.visit(name, read) : second.visit(name, read)),
  };
}

const PACKAGES_INTO = {
  payload: (found) => nestedJars(SERVER_PAYLOAD, classesInto(found)),
  plugin: classesInto,
  host: (found) => either(classesInto(found), nestedJars(NESTED_LIBRARY, classesInto(found))),
} as const satisfies Record<string, (found: Set<string>) => JarVisitor>;

type JarKind = keyof typeof PACKAGES_INTO;

interface IndexedJar {
  file: string;
  kind: JarKind;
}

interface JarPackages {
  kind: JarKind;
  names: readonly string[];
  cached: boolean;
}

const CACHED_PACKAGES = z.array(z.string()).nullable();

async function mapInBatches<T, R>(items: readonly T[], map: (item: T) => Promise<R>): Promise<R[]> {
  const results: R[] = [];
  for (let next = 0; next < items.length; next += JARS_AT_ONCE) {
    results.push(...(await Promise.all(items.slice(next, next + JARS_AT_ONCE).map(map))));
  }
  return results;
}

async function cacheName({ file, kind }: IndexedJar): Promise<string> {
  const content = await sha256OfFile(file);
  return `${createHash("sha256").update(`${String(INDEX_VERSION)}:${kind}:${content}`).digest("hex")}.json`;
}

async function packagesOf({ file, kind }: IndexedJar, cacheFile: string): Promise<JarPackages> {
  const known = readJson(cacheFile, CACHED_PACKAGES, null);
  if (known !== null) return { kind, names: known, cached: true };
  const found = new Set<string>();
  await walkJar(file, PACKAGES_INTO[kind](found));
  const names = [...found].sort();
  writeJson(cacheFile, names);
  return { kind, names, cached: false };
}

export async function buildLeakIndex(
  pluginJar: string,
  payloadArchive: string,
  hostJars: readonly string[],
  cache = join(CACHE_DIR, "console-leaks"),
): Promise<LeakIndex> {
  const jars: IndexedJar[] = [
    { file: payloadArchive, kind: "payload" },
    { file: pluginJar, kind: "plugin" },
    ...hostJars.map((file): IndexedJar => ({ file, kind: "host" })),
  ];
  const byContent = new Map(await mapInBatches(jars, async (jar) => [await cacheName(jar), jar] as const));
  const indexed = await mapInBatches([...byContent], async ([name, jar]) => packagesOf(jar, join(cache, name)));
  const read = indexed.filter((jar) => !jar.cached).length;
  if (read > 0) removeOlderThan(cache, REPORT_RETENTION_MS);
  const server = indexed.filter((jar) => jar.kind === "payload").flatMap((jar) => jar.names);
  const provided = new Set(indexed.filter((jar) => jar.kind !== "payload").flatMap((jar) => jar.names));
  const leaking = new Set(server.filter((name) => !provided.has(name)));
  if (leaking.size === 0) throw new Error(`no server payload packages found in ${payloadArchive}; is it a modl 3 embedded archive?`);
  return { packages: leaking, jars: { read, cached: indexed.length - read } };
}

export function leakedPackages(index: LeakIndex, text: string): string[] {
  const found = new Set<string>();
  for (const match of text.matchAll(PACKAGE_REFERENCE)) {
    if (index.packages.has(match[0])) found.add(match[0]);
  }
  return [...found];
}
