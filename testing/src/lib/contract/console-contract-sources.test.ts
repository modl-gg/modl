import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import {
  CommandSourceMessages, CompatibilityMessages, ConsolePatterns, DatabaseMoveMessages, HostedImportMessages, ImportMessages, LiveModerationMessages, ProxyCommandMessages, ServerUpdateMessages,
  StartupFailurePatterns, TranscriptionMessages, UpdateMessages,
} from "./contract";
import { REPO_ROOT } from "../paths";
import { PRODUCT_SOURCES } from "./product-sources";
import { literalRuns } from "./regex-samples";
import { escapeRegExp } from "../util";

const PRODUCT_PATTERNS: Readonly<Record<string, Readonly<Record<string, RegExp>>>> = {
  ConsolePatterns,
  LiveModerationMessages,
  TranscriptionMessages,
  ImportMessages,
  HostedImportMessages,
  ProxyCommandMessages,
  UpdateMessages,
  ServerUpdateMessages,
  DatabaseMoveMessages,
  CompatibilityMessages,
  StartupFailurePatterns,
  CommandSourceMessages,
};

const PRINTED_BY_OTHER_SOFTWARE: Readonly<Record<string, string>> = {
  "ConsolePatterns.paperReady": "Minecraft servers print it once they are up",
  "ConsolePatterns.bungeecordReady": "BungeeCord prints it once it listens",
  "ConsolePatterns.pluginFailed": "the server software reports a plugin or mod that failed",
  "ConsolePatterns.sqliteNativeAccessWarning": "the JVM warns about native access",
};

const ASSEMBLED_FROM: readonly (readonly string[])[] = [
  [", behind-proxy mode", ")."],
  ["Downloading the built-in panel (", "modl-embedded-"],
  [".zip", " does not match this modl plugin jar ("],
  ["and enter it (valid ", "1 ", "hour", ")."],
  ["If this console is unreliable, ", "stop the server, ", "set"],
  ["was created with mode: ", "behind-proxy", "."],
  ["Could not attach a late voice clip", " to ticket"],
  ["Could not attach a late replay", " to ticket"],
  ["). Returning to ", "modl"],
  [").", " Starting modl"],
  ["must be a section; ", "command blocks and /execute as stay off"],
  ["is ready. ", "Restart this"],
  ["is being downloaded for this server. ", "Restart this"],
  ["was cancelled. ", "Restart this"],
];

const PANEL_LOCATIONS = [
  "backend/src/main/java/gg/modl/backend/instance/PanelLocations.java",
  "minecraft/core/src/main/java/gg/modl/minecraft/core/connection/PanelLocations.java",
] as const;
const ADD_SERVER = "Panel > Settings > General > Minecraft servers > Add server";
const PANEL_PATH_CONSTANT = /"(Panel > [^"]+)"/g;
const NAMED_ELSEWHERE = [/https?:\/\/\S*/, /modl is not running: /, /\[[\w-]+\] /, /[\w-]+(?:\.[\w-]+)+/, /MODL_[A-Z_]+/];
const SHORTEST_CHECKED_PIECE = 12;

interface CheckedPiece {
  pattern: string;
  piece: string;
}

function panelPaths(): string[] {
  const constants = PANEL_LOCATIONS.flatMap((file) => [...readFileSync(join(REPO_ROOT, file), "utf8").matchAll(PANEL_PATH_CONSTANT)].map((match) => match[1] ?? ""));
  return [...new Set([...constants, ADD_SERVER])].sort((left, right) => right.length - left.length);
}

function checkedPieces(): CheckedPiece[] {
  const cut = new RegExp([...panelPaths().map(escapeRegExp), ...NAMED_ELSEWHERE.map((part) => part.source)].join("|"));
  return Object.entries(PRODUCT_PATTERNS).flatMap(([group, patterns]) =>
    Object.entries(patterns).flatMap(([name, pattern]) =>
      literalRuns(pattern)
        .flatMap((run) => run.split(cut))
        .map((piece) => ({ pattern: `${group}.${name}`, piece: piece.trim() }))
        .filter(({ piece }) => piece.length >= SHORTEST_CHECKED_PIECE)));
}

function printed(piece: string): boolean {
  return [...PRODUCT_SOURCES.values()].some((source) => source.includes(piece));
}

const NOT_IN_ONE_SOURCE = checkedPieces().filter(({ piece }) => !printed(piece));

await test("literal runs are cut at groups, classes, and quantifiers, and keep the text inside them", () => {
  assert.deepEqual(literalRuns(/^Port (\d+) is in use, (?:stopping|so the panel waits)\.$/), ["Port ", " is in use, ", "stopping", "so the panel waits", "."]);
  assert.deepEqual(literalRuns(/one\/two|thre+e/), ["one/two", "thr", "e", "e"]);
});

await test("every console text the harness waits for is printed by the product", () => {
  const assembled = new Set(ASSEMBLED_FROM.map((fragments) => fragments.join("")));
  const unknown = NOT_IN_ONE_SOURCE
    .filter(({ pattern, piece }) => !Object.hasOwn(PRINTED_BY_OTHER_SOFTWARE, pattern) && !assembled.has(piece))
    .map(({ pattern, piece }) => `${pattern}: ${piece}`);
  assert.deepEqual(unknown, []);
});

await test("every fragment of a text the product assembles is printed by the product", () => {
  assert.deepEqual(ASSEMBLED_FROM.flat().filter((fragment) => !printed(fragment)), []);
});

await test("no exception outlives the text it was made for", () => {
  const pieces = new Set(NOT_IN_ONE_SOURCE.map(({ piece }) => piece));
  const patterns = new Set(NOT_IN_ONE_SOURCE.map(({ pattern }) => pattern));
  assert.deepEqual(ASSEMBLED_FROM.map((fragments) => fragments.join("")).filter((piece) => !pieces.has(piece)), []);
  assert.deepEqual(Object.keys(PRINTED_BY_OTHER_SOFTWARE).filter((pattern) => !patterns.has(pattern)), []);
});
