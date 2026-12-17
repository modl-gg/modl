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
        paths.push({ pattern: globToRegExp(glob), areas: parseAreas(rest, place) });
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

function mentionNames(rule: MentionRule, root: string): string[] {
  const directory = join(root, rule.directory);
  if (!existsSync(directory)) return [];
  return readdirSync(directory)
    .filter((name) => !name.startsWith(".") && name.startsWith(rule.prefix) && name.endsWith(rule.suffix) && name.length >= rule.prefix.length + rule.suffix.length)
    .filter((name) => isFile(join(directory, name)))
    .map((name) => name.slice(rule.prefix.length, name.length - rule.suffix.length).toLowerCase());
}

function mentionsListName(file: string, rule: MentionRule, root: string): boolean {
  const path = join(root, file);
  const text = isFile(path) ? readFileSync(path, "latin1").toLowerCase() : "";
  return mentionNames(rule, root).some((name) => file.toLowerCase().includes(name) || text.includes(name));
}

function sortedUnique(areas: readonly Area[]): Area[] {
  return [...new Set(areas)].sort();
}

export function fileAreas(file: string, table: AreaTable, root: string): FileAreas {
  const matched = table.paths.filter((rule) => rule.pattern.test(file));
  const paths = matched.length === 0 ? table.defaults : matched.flatMap((rule) => rule.areas);
  const mentioned = table.mentions.filter((rule) => mentionsListName(file, rule, root)).flatMap((rule) => rule.areas);
  return { paths: sortedUnique(paths), mentions: sortedUnique(mentioned) };
}

export function allAreas(areas: FileAreas): Area[] {
  return sortedUnique([...areas.paths, ...areas.mentions]);
}
