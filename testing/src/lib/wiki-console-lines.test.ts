import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import test from "node:test";
import { EXPECTED_MODL_LINES } from "./console-policy";
import { CommandSourceMessages, ConsolePatterns } from "./contract";
import { REPO_ROOT } from "./paths";
import { ConsoleQuoteMatcher, pageQuotes, quoteFragments, unlabelledFenceLines, wikiConsoleQuotes, type WikiQuote } from "./wiki-console-quotes";

interface PrintedConstant {
  value: string;
  definition: string;
}

interface PrintedWithoutPattern {
  quote: string;
  printedBy?: readonly (readonly string[])[];
  constants?: readonly PrintedConstant[];
}

const WIKI = join(REPO_ROOT, "wiki");
const SHORTEST_PRINTED_PIECE = 3;
const NUMBER = /\d+/g;
const STRING_CONCATENATION = /"\s*\+\s*"/g;
const COLOR_CODE = /&[0-9a-fk-or]/g;

const SOURCE_ROOTS = ["backend", "minecraft", "libs"] as const;
const MAIN_SOURCES = "/src/main/";
const PROTO_SOURCES = "proto/proto";
const SKIPPED_DIRECTORIES: ReadonlySet<string> = new Set(["build", "node_modules", ".gradle", "bin", "out"]);
const SOURCE_EXTENSIONS = [".java", ".kt", ".yml", ".yaml", ".properties", ".txt", ".json", ".proto"] as const;
const BUILD_CONSTANTS = "gradle.properties";
const CONFIGURATION_FILES = ["docker-compose.yml", "Dockerfile"] as const;
const YAML_PROBLEM_PIECES = ["not valid YAML", "at line", ", column"] as const;
const MACHINE_CODE = /`([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)`/g;
const ENVIRONMENT_VARIABLE_PREFIX = "MODL_";

const PRINTED_WITHOUT_PATTERN: readonly PrintedWithoutPattern[] = [
  {
    quote: "PacketEvents is not installed, but modl needs PacketEvents 2.15.1 or newer",
    printedBy: [["PacketEvents is not installed, but modl needs PacketEvents", "2.15.1", "or newer"]],
  },
  {
    quote: "connection.yml: mode must be one of embedded, remote, behind-proxy",
    printedBy: [[": mode must be one of"]],
  },
  {
    quote: "remote.api-key is empty",
    printedBy: [["remote.api-key", "is empty"]],
  },
  {
    quote: "embedded.port is <n>, the RCON port of this server",
    printedBy: [[", the RCON port of this server"]],
    constants: [{ value: "embedded.port", definition: 'EMBEDDED_PORT = "embedded.port"' }],
  },
  {
    quote: "The built-in panel needs Java 21 or newer",
    printedBy: [["The built-in panel needs Java", "or newer"]],
    constants: [{ value: "21", definition: "modl.serverJava=21" }],
  },
  { quote: "is not allowed to listen on port" },
  {
    quote: "The built-in panel could not download modl-embedded-<version>.zip",
    printedBy: [["The built-in panel could not download"]],
  },
  { quote: "The built-in panel could not download <library> from Maven Central" },
  { quote: "The built-in panel could not save" },
  {
    quote: "modl-embedded-<version>.zip does not match this modl plugin jar",
    printedBy: [["does not match this modl plugin jar"]],
  },
  { quote: "The modl release at <url> does not verify" },
  {
    quote: "does not list the modl-embedded-<version>.zip this plugin jar pins",
    printedBy: [["does not list the", "this plugin jar pins"]],
  },
  {
    quote: "The built-in panel made no startup progress for 180 seconds",
    printedBy: [["The built-in panel made no startup progress for", "seconds"]],
    constants: [{ value: "180", definition: "EMBEDDED_IDLE_SECONDS = 180" }],
  },
  {
    quote: "The built-in panel cannot start: Another process is using <folder>",
    printedBy: [["The built-in panel cannot start:"], ["Another process is using"]],
  },
  { quote: "The Cloudflare Tunnel needs the panel's https address" },
  { quote: "The Cloudflare Tunnel needs its token" },
  { quote: "is not a Cloudflare Tunnel token" },
  { quote: "Fabric Loader <version> does not let mods add libraries to the class path" },
  { quote: "Failed to connect to the modl server at <url>, retrying in <n>s (<cause>)" },
  {
    quote: "[network] Staff tools on this server stay off: the modl server ended live updates (<reason>)",
  },
  {
    quote: "[server-features] Failed to reload <file>: not valid YAML at line <n>, column <n>",
    printedBy: [["[server-features] Failed to reload"], YAML_PROBLEM_PIECES],
  },
  {
    quote: "Failed to reload <file>: <setting> must be a section",
    printedBy: [["Failed to reload"], ["must be a section"]],
  },
  {
    quote: "[config] Failed to reload <file>: not valid YAML at line <n>, column <n>",
    printedBy: [["[config] Failed to reload"], YAML_PROBLEM_PIECES],
  },
  { quote: "Error reloading: <file>: ..." },
  {
    quote: "[config] Failed to load <file>: not valid YAML at line <n>, column <n>",
    printedBy: [["[config] Failed to load"], YAML_PROBLEM_PIECES],
  },
  {
    quote: "Cloudflare Tunnel cannot start: cloudflared <version> could not be downloaded from <url>",
    printedBy: [["Cloudflare Tunnel cannot start:"], ["cloudflared", "could not be downloaded from"]],
  },
  {
    quote: "Cloudflare Tunnel cannot start: cloudflared could not be started from <path>",
    printedBy: [["Cloudflare Tunnel cannot start:"], ["cloudflared could not be started from"]],
  },
  { quote: "Cloudflare Tunnel cannot start: modl has no cloudflared build for <platform>" },
  { quote: "The data directory does not allow executing native libraries" },
  {
    quote: "Another process is using <data folder>/database. Give each server its own data directory.",
    printedBy: [["Another process is using", ". Give each server its own data directory."]],
  },
  {
    quote: "Another modl server is using this database. Stop it, or give each server its own database.",
  },
  {
    quote: "MODL_DATABASE_URL (connection.yml embedded.database.url) must not contain a user name or password",
    printedBy: [["MODL_DATABASE_URL (connection.yml embedded.database.url)", "must not contain a user name or password"]],
  },
  {
    quote: "MODL_DATABASE_URL (connection.yml embedded.database.url) must not set useAffectedRows",
    printedBy: [["MODL_DATABASE_URL (connection.yml embedded.database.url)", "must not set useAffectedRows"]],
  },
  {
    quote: "modl cannot start: this database was moved to <database> at <time>.",
    printedBy: [["modl cannot start:", "this database was moved to"]],
  },
  {
    quote: "modl cannot start: <database> does not hold the copy modl made, so the next start uses <previous> again.",
  },
  {
    quote: "<data folder>/database-connection.json is not a valid modl database choice",
    printedBy: [["database-connection.json", "is not a valid modl database choice"]],
  },
  { quote: "An update from modl <a> to <b> is unfinished" },
  {
    quote: "modl <b> has been starting for more than <n> minutes after the update from <a>",
  },
  {
    quote: "modl cannot start: the storage set by MODL_STORAGE cannot be used: <reason>.",
    printedBy: [["modl cannot start:", "the storage set by MODL_STORAGE cannot be used:"]],
  },
  { quote: "In-game panel login is disabled because this server does not verify player accounts." },
  { quote: "You must verify your identity before using staff commands. Use /verify" },
  { quote: "GUI menus are not available on this server." },
  { quote: "Punishment types not loaded." },
  { quote: "Missing locale: <key>" },
  {
    quote: "locale_config.date_format '<pattern>' has <problem>; using MM/dd/yyyy HH:mm.",
    printedBy: [["locale_config.date_format", "; using", "MM/dd/yyyy HH:mm"]],
  },
];

const SPRING_BOOT_LINES: ReadonlySet<string> = new Set(["APPLICATION FAILED TO START"]);

const HARNESS = new ConsoleQuoteMatcher([
  ...EXPECTED_MODL_LINES.map((rule) => rule.pattern),
  ...Object.values(ConsolePatterns),
  ...Object.values(CommandSourceMessages),
]);
const QUOTES = wikiConsoleQuotes(WIKI);
const QUOTED = new Set(QUOTES.map((quote) => quote.text));

function located(quote: WikiQuote): string {
  return `wiki/${quote.page}:${quote.line}: ${quote.text}`;
}

function normalizedSource(text: string): string {
  return text.replace(STRING_CONCATENATION, "").replace(COLOR_CODE, "").replaceAll('\\"', '"').replaceAll("''", "'");
}

function sourceFiles(directory: string, admitted: (path: string) => boolean): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) return SKIPPED_DIRECTORIES.has(entry.name) ? [] : sourceFiles(path, admitted);
    return entry.isFile() && SOURCE_EXTENSIONS.some((extension) => entry.name.endsWith(extension)) && admitted(path) ? [path] : [];
  });
}

const PRODUCT_SOURCES: ReadonlyMap<string, string> = new Map(
  [
    ...SOURCE_ROOTS.flatMap((root) => sourceFiles(join(REPO_ROOT, root), (path) => path.includes(MAIN_SOURCES))),
    ...sourceFiles(join(REPO_ROOT, PROTO_SOURCES), () => true),
  ].map((path) => [relative(REPO_ROOT, path), normalizedSource(readFileSync(path, "utf8"))]),
);
const CONSTANT_SOURCES: readonly string[] = [...PRODUCT_SOURCES.values(), readFileSync(join(REPO_ROOT, BUILD_CONSTANTS), "utf8")];

function printingSources(pieces: readonly string[]): string[] {
  return [...PRODUCT_SOURCES].filter(([, text]) => pieces.every((piece) => text.includes(piece))).map(([path]) => path);
}

function printedGroups(entry: PrintedWithoutPattern): readonly (readonly string[])[] {
  return entry.printedBy ?? [quoteFragments(entry.quote).filter((piece) => piece.length >= SHORTEST_PRINTED_PIECE)];
}

await test("every console line the wiki quotes matches a harness pattern or is listed as printed without one", () => {
  const listed = new Set(PRINTED_WITHOUT_PATTERN.map((entry) => entry.quote));
  const unexplained = QUOTES.filter((quote) => !SPRING_BOOT_LINES.has(quote.text) && !listed.has(quote.text) && !HARNESS.matches(quote.text));
  assert.deepEqual(unexplained.map(located), []);
});

await test("every line listed as printed without a harness pattern is quoted, has no pattern, and is still printed by one product source", () => {
  for (const entry of PRINTED_WITHOUT_PATTERN) {
    assert.ok(QUOTED.has(entry.quote), `${entry.quote} is no longer quoted by the wiki`);
    assert.ok(!HARNESS.matches(entry.quote), `${entry.quote} matches a harness pattern now, so it no longer needs its entry`);
    const groups = printedGroups(entry);
    const constants = entry.constants ?? [];
    const checked = [...groups.flat(), ...constants.map((constant) => constant.value)];
    for (const number of entry.quote.match(NUMBER) ?? []) {
      assert.ok(checked.some((piece) => piece.includes(number)), `${number} of ${entry.quote} is not checked against its source`);
    }
    for (const piece of checked) assert.ok(entry.quote.includes(piece), `${piece} is not part of ${entry.quote}`);
    for (const pieces of groups) {
      assert.ok(printingSources(pieces).length > 0, `no product source prints all of ${pieces.map((piece) => `"${piece}"`).join(", ")} of ${entry.quote}`);
    }
    for (const { value, definition } of constants) {
      assert.ok(definition.includes(value), `the definition ${definition} does not hold ${value}`);
      assert.ok(CONSTANT_SOURCES.some((text) => text.includes(definition)), `no product source defines ${definition} for ${entry.quote}`);
    }
  }
});

function wikiMachineCodes(): Map<string, string> {
  const codes = new Map<string, string>();
  for (const page of readdirSync(WIKI).filter((name) => name.endsWith(".md")).sort()) {
    for (const match of readFileSync(join(WIKI, page), "utf8").matchAll(MACHINE_CODE)) {
      const code = match[1];
      if (code !== undefined && !codes.has(code)) codes.set(code, `wiki/${page}`);
    }
  }
  return codes;
}

function definedWords(): ReadonlySet<string> {
  const texts = [...PRODUCT_SOURCES.values(), ...CONFIGURATION_FILES.map((file) => readFileSync(join(REPO_ROOT, file), "utf8"))];
  return new Set(texts.flatMap((text) => text.match(/[A-Z][A-Z0-9_]*/g) ?? []));
}

function definedCodes(): ReadonlySet<string> {
  const codes = new Set<string>();
  for (const [path, text] of PRODUCT_SOURCES) {
    for (const match of text.matchAll(/"([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)"/g)) if (match[1] !== undefined) codes.add(match[1]);
    if (path.endsWith(".java")) for (const match of text.matchAll(/^\s+([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)\s*[(,;]/gm)) if (match[1] !== undefined) codes.add(match[1]);
    if (path.endsWith(".proto")) for (const match of text.matchAll(/^\s+[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*?_CODE_([A-Z0-9_]+)\s*=/gm)) if (match[1] !== undefined) codes.add(match[1]);
  }
  return codes;
}

await test("every machine code and environment variable the wiki names exists in the product", () => {
  const codes = definedCodes();
  const words = definedWords();
  const unknown = [...wikiMachineCodes()]
    .filter(([code]) => (code.startsWith(ENVIRONMENT_VARIABLE_PREFIX) ? !words.has(code) : !codes.has(code)))
    .map(([code, page]) => `${page}: ${code}`);
  assert.deepEqual(unknown, []);
});

await test("every Spring Boot line the wiki quotes is still quoted", () => {
  for (const line of SPRING_BOOT_LINES) assert.ok(QUOTED.has(line), `${line} is no longer quoted by the wiki`);
});

await test("every code block in the wiki names its language, log for console output", () => {
  const unlabelled = readdirSync(WIKI)
    .filter((page) => page.endsWith(".md"))
    .flatMap((page) => unlabelledFenceLines(readFileSync(join(WIKI, page), "utf8")).map((line) => `wiki/${page}:${line}`));
  assert.deepEqual(unlabelled, []);
});

await test("a quote matches a pattern as a fragment, a cut line, or an example, and a reworded quote does not", () => {
  const matcher = new ConsoleQuoteMatcher([
    /Moving the uploaded files to (?:S3|local) storage stopped\. Open Panel > Settings > System > Storage to retry\./,
    /The built-in panel is listening on port \d+\. It opens only if your host forwards port \d+ to this server/,
    /Players are connecting from [a-z ]+ addresses, so their real IPs are not being forwarded\. modl will not link accounts by these addresses\./,
    /\S+ joined without passing modl's login check/,
    /\[network\] Connected to the modl network at \S+(?: as \S+)?\./,
  ]);

  assert.ok(matcher.matches("Moving the uploaded files to <kind> storage stopped"));
  assert.ok(matcher.matches("The built-in panel is listening on port 8080. It opens only if your host forwards port 8080 to this server; ..."));
  assert.ok(matcher.matches("Players are connecting from private addresses, so their real IPs are not being forwarded"));
  assert.ok(matcher.matches("<name> joined without passing modl's login check"));
  assert.ok(matcher.matches("[network] Connected to the modl network at https://panel.example.com as survival."));
  assert.ok(!matcher.matches("Moving the uploaded files to <kind> storage failed"));
  assert.ok(!matcher.matches("Players are connecting from private addresses, so their real IPs are lost"));
  assert.ok(!matcher.matches("The whole server joined without passing modl's login check"));
  assert.ok(!matcher.matches("[network] Connected to the modl network at https://panel.example.com as the survival server."));
  assert.ok(!matcher.matches("The built-in panel is listening on port 8080. It opens only if your host forwards port 8080 to this machine"));
  assert.ok(!matcher.matches("ing"));
});

await test("quotes are read from message tables, unlabelled code blocks, and printed spans", () => {
  const markdown = [
    "Start it. It prints `[modl] modl is running (Spigot).` and `/modl status` answers.",
    "",
    "| Message | Fix |",
    "|---|---|",
    "| `Lost the connection` or `/modl reload` | Restart. |",
    "| `Backed up` | Anything else prints `Restart modl to finish the move` |",
    "",
    "| Setting | Value |",
    "|---|---|",
    "| `port` | `8080` |",
    "",
    "```log",
    "modl is not running: <reason>",
    "<remedy>",
    "```",
    "```",
    "java -jar modl-server.jar",
    "```",
    "```yaml",
    "mode: embedded",
    "```",
  ].join("\n");

  assert.deepEqual(
    pageQuotes("Example.md", markdown).map((quote) => quote.text),
    ["modl is running (Spigot).", "Lost the connection", "Restart modl to finish the move", "Backed up", "modl is not running: <reason>"],
  );
});
