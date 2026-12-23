import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { z } from "zod";

export const AREA_TABLE_FILE = ".github/areas.txt";

export const AREAS = ["wiki", "panel", "panel-source", "harness", "build-logic", "backend", "minecraft", "lib", "proto", "image", "sql", "java", "all", "compatibility-shims"] as const;

const areaSchema = z.enum(AREAS);

export type Area = z.infer<typeof areaSchema>;

const GLOB_CHARACTERS = /^[A-Za-z0-9._/*-]+$/;
const MENTION_GLOB = /^((?:[A-Za-z0-9._/-]*\/)?)([A-Za-z0-9._-]*)\*([A-Za-z0-9._-]*)$/;

interface PathRule {
  glob: string;
  pattern: RegExp;
  areas: readonly Area[];
}

interface MentionRule {
  directory: string;
  prefix: string;
  suffix: string;
  areas: readonly Area[];
}

export interface AreaTable {
  paths: readonly PathRule[];
  defaults: readonly Area[];
  mentions: readonly MentionRule[];
}

export interface FileAreas {
  paths: readonly Area[];
  mentions: readonly Area[];
}

export function globToRegExp(glob: string): RegExp {
  const escaped = glob.replace(/[.+^${}()|[\]\\]/g, "\\$&").replace(/\*/g, ".*").replace(/\?/g, ".");
  return new RegExp(`^${escaped}$`);
}

function parseAreas(words: readonly string[], place: string): Area[] {
  return words.map((word) => {
    const parsed = areaSchema.safeParse(word);
    if (!parsed.success) throw new Error(`${place} names the unknown area '${word}'`);
    return parsed.data;
  });
}

export function parseAreaTable(text: string, source: string): AreaTable {
  const paths: PathRule[] = [];
  const mentions: MentionRule[] = [];
  let defaults: Area[] = [];
  text.split("\n").forEach((line, index) => {
    const words = line.trim().split(/\s+/).filter((word) => word !== "");
    const [kind, glob = "", ...rest] = words;
    if (kind === undefined) return;
    const place = `${source} line ${String(index + 1)}`;
    switch (kind) {
      case "path":
        if (!GLOB_CHARACTERS.test(glob)) throw new Error(`${place} has the invalid glob '${glob}'`);
        paths.push({ glob, pattern: globToRegExp(glob), areas: parseAreas(rest, place) });
        return;
      case "default":
        defaults = parseAreas(words.slice(1), place);
        return;
      case "mention": {
        const parts = MENTION_GLOB.exec(glob);
        if (parts === null) throw new Error(`${place} needs a glob with one * in its file name, not '${glob}'`);
        const [, directory = "", namePrefix = "", suffix = ""] = parts;
        mentions.push({ directory, prefix: namePrefix, suffix, areas: parseAreas(rest, place) });
        return;
      }
      default:
        throw new Error(`${place} starts with '${kind}', not path, default, or mention`);
    }
  });
  return { paths, defaults, mentions };
}

export function readAreaTable(root: string): AreaTable {
  return parseAreaTable(readFileSync(join(root, AREA_TABLE_FILE), "utf8"), AREA_TABLE_FILE);
}

function isFile(path: string): boolean {
  return existsSync(path) && statSync(path).isFile();
}

interface MentionList {
  name: string;
  path: string;
}

function mentionLists(rule: MentionRule, root: string): MentionList[] {
  const directory = join(root, rule.directory);
  if (!existsSync(directory)) return [];
  return readdirSync(directory)
    .filter((name) => !name.startsWith(".") && name.startsWith(rule.prefix) && name.endsWith(rule.suffix) && name.length >= rule.prefix.length + rule.suffix.length)
    .filter((name) => isFile(join(directory, name)))
    .map((name) => ({ name: name.slice(rule.prefix.length, name.length - rule.suffix.length), path: join(directory, name) }));
}

function listedPaths(text: string): string[] {
  return text.split("\n").map((line) => line.trim()).filter((line) => line !== "").map((line) => line.split(" ", 1)[0] ?? "");
}

const LOCKFILE_NAMES = ["package-lock.json"];
const LOCK_EXTENSION = ".lock";
const BINARY_SNIFF_BYTES = 8000;

function escapedPattern(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

export function shimMarker(name: string): RegExp {
  const lower = escapedPattern(name);
  const capitalized = escapedPattern(name.charAt(0).toUpperCase() + name.slice(1));
  const upper = escapedPattern(name.toUpperCase());
  return new RegExp(`(?<![A-Za-z0-9])${lower}(?![a-z0-9])|(?<![A-Z])${capitalized}(?![a-z0-9])|(?<![A-Za-z0-9])${upper}(?![a-z0-9])`);
}

export function isLockfile(path: string): boolean {
  return LOCKFILE_NAMES.some((name) => path === name || path.endsWith(`/${name}`)) || path.endsWith(LOCK_EXTENSION);
}

function searchedText(path: string): string {
  if (!isFile(path)) return "";
  const content = readFileSync(path);
  return content.subarray(0, BINARY_SNIFF_BYTES).includes(0) ? "" : content.toString("latin1");
}

export function mentionsShim(file: string, name: string, root: string): boolean {
  if (isLockfile(file)) return false;
  const marker = shimMarker(name);
  return marker.test(file) || marker.test(searchedText(join(root, file)));
}

function isListedIn(file: string, list: MentionList): boolean {
  return listedPaths(readFileSync(list.path, "utf8")).includes(file);
}

function mentionsList(file: string, rule: MentionRule, root: string): boolean {
  return mentionLists(rule, root).some((list) => isListedIn(file, list) || mentionsShim(file, list.name, root));
}

function sortedUnique(areas: readonly Area[]): Area[] {
  return [...new Set(areas)].sort();
}

export function fileAreas(file: string, table: AreaTable, root: string): FileAreas {
  const matched = table.paths.filter((rule) => rule.pattern.test(file));
  const paths = matched.length === 0 ? table.defaults : matched.flatMap((rule) => rule.areas);
  const mentioned = table.mentions.filter((rule) => mentionsList(file, rule, root)).flatMap((rule) => rule.areas);
  return { paths: sortedUnique(paths), mentions: sortedUnique(mentioned) };
}

export function isDocsOnly(file: string, table: AreaTable, root: string): boolean {
  const areas = fileAreas(file, table, root);
  return areas.paths.length === 0 && areas.mentions.length === 0;
}

export function allAreas(areas: FileAreas): Area[] {
  return sortedUnique([...areas.paths, ...areas.mentions]);
}
