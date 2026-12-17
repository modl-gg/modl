import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { EXPECTED_MODL_LINES } from "./console-policy";
import { CommandSourceMessages, ConsolePatterns } from "./contract";
import { REPO_ROOT } from "./paths";
import { ConsoleQuoteMatcher, pageQuotes, quoteFragments, unlabelledFenceLines, wikiConsoleQuotes, type WikiQuote } from "./wiki-console-quotes";

interface PrintedWithoutPattern {
  quote: string;
  sources: readonly string[];
  printed?: readonly string[];
}

const WIKI = join(REPO_ROOT, "wiki");
const SHORTEST_PRINTED_PIECE = 3;
const NUMBER = /\d+/g;
const STRING_CONCATENATION = /"\s*\+\s*"/g;
const COLOR_CODE = /&[0-9a-fk-or]/g;

const CORE = "minecraft/core/src/main/java/gg/modl/minecraft/core";
const CORE_LOCALE = "minecraft/core/src/main/resources/gg/modl/minecraft/core/locale/en_US.yml";
const FEATURES = "minecraft/server-features/src/main/java/gg/modl/minecraft/features";
const FABRIC = "minecraft/platforms/fabric/common/src/main/java/gg/modl/minecraft/fabric";
const UPDATE_PROTOCOL = "libs/update-protocol/src/main/java/gg/modl/update";
const BACKEND = "backend/src/main/java/gg/modl/backend";
const YAML_PROBLEMS = `${CORE}/config/YamlProblems.java`;
const YAML_PROBLEM_PIECES = ["not valid YAML", "at line", ", column"] as const;

const PRINTED_WITHOUT_PATTERN: readonly PrintedWithoutPattern[] = [
  {
    quote: "PacketEvents is not installed, but modl needs PacketEvents 2.15.1 or newer",
    sources: [`${CORE}/packet/PacketEventsVersion.java`],
    printed: ["PacketEvents is not installed, but modl needs PacketEvents", "2.15.1", "or newer"],
  },
  {
    quote: "connection.yml: mode must be one of embedded, remote, behind-proxy",
    sources: [`${CORE}/connection/ConnectionConfigReader.java`],
    printed: [": mode must be one of"],
  },
  {
    quote: "remote.api-key is empty",
    sources: [`${CORE}/connection/ConnectionConfigValidator.java`, `${CORE}/connection/ConnectionYaml.java`],
    printed: ["remote.api-key", "is empty"],
  },
  {
    quote: "embedded.port is <n>, the RCON port of this server",
    sources: [`${CORE}/connection/GamePortGuard.java`, `${CORE}/connection/ConnectionYaml.java`],
    printed: ["embedded.port", ", the RCON port of this server"],
  },
  {
    quote: "The built-in panel needs Java 21 or newer",
    sources: [`${CORE}/embedded/EmbeddedServerHost.java`, "gradle.properties"],
    printed: ["The built-in panel needs Java", "21", "or newer"],
  },
  { quote: "is not allowed to listen on port", sources: [`${CORE}/embedded/PortProbe.java`] },
  {
    quote: "The built-in panel could not download modl-embedded-<version>.zip",
    sources: [`${CORE}/embedded/ReleaseDownloads.java`],
    printed: ["The built-in panel could not download"],
  },
  { quote: "The built-in panel could not download <library> from Maven Central", sources: [`${CORE}/embedded/MavenCentralDownloader.java`] },
  { quote: "The built-in panel could not save", sources: [`${CORE}/embedded/ReleaseDownloads.java`] },
  {
    quote: "modl-embedded-<version>.zip does not match this modl plugin jar",
    sources: [`${CORE}/embedded/ReleaseArtifacts.java`],
    printed: ["does not match this modl plugin jar"],
  },
  { quote: "The modl release at <url> does not verify", sources: [`${CORE}/embedded/ReleaseArtifacts.java`] },
  {
    quote: "does not list the modl-embedded-<version>.zip this plugin jar pins",
    sources: [`${CORE}/embedded/ReleaseArtifacts.java`],
    printed: ["does not list the", "this plugin jar pins"],
  },
  {
    quote: "The built-in panel made no startup progress for 180 seconds",
    sources: [`${CORE}/boot/StartupWatch.java`, `${UPDATE_PROTOCOL}/AttemptClock.java`],
    printed: ["The built-in panel made no startup progress for", "180", "seconds"],
  },
  {
    quote: "The built-in panel cannot start: Another process is using <folder>",
    sources: [`${CORE}/embedded/EmbeddedServerLock.java`, `${UPDATE_PROTOCOL}/HostLocks.java`],
    printed: ["The built-in panel cannot start:", "Another process is using"],
  },
  { quote: "The Cloudflare Tunnel needs the panel's https address", sources: [`${BACKEND}/tunnel/TunnelEnvironment.java`] },
  { quote: "The Cloudflare Tunnel needs its token", sources: [`${BACKEND}/tunnel/TunnelEnvironment.java`] },
  { quote: "is not a Cloudflare Tunnel token", sources: [`${BACKEND}/tunnel/TunnelEnvironment.java`] },
  { quote: "Fabric Loader <version> does not let mods add libraries to the class path", sources: [`${FABRIC}/LoaderClassPath.java`] },
  { quote: "Failed to connect to the modl server at <url>, retrying in <n>s (<cause>)", sources: [`${CORE}/boot/BackendConnector.java`] },
  {
    quote: "[network] Staff tools on this server stay off: the modl server ended live updates (<reason>)",
    sources: [`${CORE}/network/link/NetworkMemberLink.java`],
  },
  {
    quote: "[server-features] Failed to reload <file>: not valid YAML at line <n>, column <n>",
    sources: [`${FEATURES}/AbstractServerFeatures.java`, YAML_PROBLEMS],
    printed: ["[server-features] Failed to reload", ...YAML_PROBLEM_PIECES],
  },
  {
    quote: "Failed to reload <file>: <setting> must be a section",
    sources: [`${FEATURES}/AbstractServerFeatures.java`, `${FEATURES}/config/StaffModeConfig.java`],
  },
  {
    quote: "[config] Failed to reload <file>: not valid YAML at line <n>, column <n>",
    sources: [`${CORE}/config/ConfigFileNotices.java`, YAML_PROBLEMS],
    printed: ["[config] Failed to reload", ...YAML_PROBLEM_PIECES],
  },
  { quote: "Error reloading: <file>: ...", sources: [CORE_LOCALE] },
  {
    quote: "[config] Failed to load <file>: not valid YAML at line <n>, column <n>",
    sources: [`${CORE}/config/ConfigFileNotices.java`, YAML_PROBLEMS],
    printed: ["[config] Failed to load", ...YAML_PROBLEM_PIECES],
  },
  {
    quote: "Cloudflare Tunnel cannot start: cloudflared <version> could not be downloaded from <url>",
    sources: [`${BACKEND}/tunnel/CloudflareTunnel.java`, `${BACKEND}/tunnel/cloudflared/CloudflaredInstaller.java`],
    printed: ["Cloudflare Tunnel cannot start:", "cloudflared", "could not be downloaded from"],
  },
  {
    quote: "Cloudflare Tunnel cannot start: cloudflared could not be started from <path>",
    sources: [`${BACKEND}/tunnel/CloudflareTunnel.java`, `${BACKEND}/tunnel/cloudflared/CloudflaredLauncher.java`],
    printed: ["Cloudflare Tunnel cannot start:", "cloudflared could not be started from"],
  },
  { quote: "Cloudflare Tunnel cannot start: modl has no cloudflared build for <platform>", sources: [`${BACKEND}/tunnel/CloudflareTunnel.java`] },
  { quote: "The data directory does not allow executing native libraries", sources: [`${BACKEND}/database/sql/SqliteNativeLibrary.java`] },
  {
    quote: "Another process is using <data folder>/database. Give each server its own data directory.",
    sources: [`${BACKEND}/database/sql/FileInstanceLock.java`],
    printed: ["Another process is using", ". Give each server its own data directory."],
  },
  {
    quote: "Another modl server is using this database. Stop it, or give each server its own database.",
    sources: [`${BACKEND}/database/sql/AdvisoryInstanceLock.java`],
  },
  {
    quote: "MODL_DATABASE_URL (connection.yml embedded.database.url) must not contain a user name or password",
    sources: [`${BACKEND}/database/sql/SqlDatabaseProperties.java`],
    printed: ["MODL_DATABASE_URL (connection.yml embedded.database.url)", "must not contain a user name or password"],
  },
  {
    quote: "MODL_DATABASE_URL (connection.yml embedded.database.url) must not set useAffectedRows",
    sources: [`${BACKEND}/database/sql/SqlDatabaseProperties.java`],
    printed: ["MODL_DATABASE_URL (connection.yml embedded.database.url)", "must not set useAffectedRows"],
  },
  {
    quote: "modl cannot start: this database was moved to <database> at <time>.",
    sources: [`${BACKEND}/database/selection/DepartureGuard.java`],
    printed: ["modl cannot start:", "this database was moved to"],
  },
  {
    quote: "modl cannot start: <database> does not hold the copy modl made, so the next start uses <previous> again.",
    sources: [`${BACKEND}/database/selection/DepartureGuard.java`],
  },
  {
    quote: "<data folder>/database-connection.json is not a valid modl database choice",
    sources: [`${BACKEND}/database/selection/DatabaseChoiceFile.java`],
    printed: ["database-connection.json", "is not a valid modl database choice"],
  },
  { quote: "An update from modl <a> to <b> is unfinished", sources: [`${BACKEND}/update/guard/UpgradeDecision.java`] },
  {
    quote: "modl <b> has been starting for more than <n> minutes after the update from <a>",
    sources: [`${BACKEND}/update/guard/StartupDeadline.java`],
  },
  {
    quote: "modl cannot start: the storage set by MODL_STORAGE cannot be used: <reason>.",
    sources: [`${BACKEND}/storage/service/ConfiguredStorageOwnership.java`],
    printed: ["modl cannot start:", "the storage set by MODL_STORAGE cannot be used:"],
  },
  { quote: "In-game panel login is disabled because this server does not verify player accounts.", sources: [CORE_LOCALE] },
  { quote: "You must verify your identity before using staff commands. Use /verify", sources: [CORE_LOCALE] },
  { quote: "GUI menus are not available on this server.", sources: [CORE_LOCALE] },
  { quote: "Punishment types not loaded.", sources: [CORE_LOCALE] },
  { quote: "Missing locale: <key>", sources: [`${CORE}/locale/LocaleManager.java`] },
  {
    quote: "locale_config.date_format '<pattern>' has <problem>; using MM/dd/yyyy HH:mm.",
    sources: [`${CORE}/util/DateFormatter.java`],
    printed: ["locale_config.date_format", "; using", "MM/dd/yyyy HH:mm"],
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

function sourceText(path: string): string {
  return readFileSync(join(REPO_ROOT, path), "utf8")
    .replace(STRING_CONCATENATION, "")
    .replace(COLOR_CODE, "")
    .replaceAll('\\"', '"')
    .replaceAll("''", "'");
}

function printedPieces(entry: PrintedWithoutPattern): readonly string[] {
  return entry.printed ?? quoteFragments(entry.quote).filter((piece) => piece.length >= SHORTEST_PRINTED_PIECE);
}

await test("every console line the wiki quotes matches a harness pattern or is listed as printed without one", () => {
  const listed = new Set(PRINTED_WITHOUT_PATTERN.map((entry) => entry.quote));
  const unexplained = QUOTES.filter((quote) => !SPRING_BOOT_LINES.has(quote.text) && !listed.has(quote.text) && !HARNESS.matches(quote.text));
  assert.deepEqual(unexplained.map(located), []);
});

await test("every line listed as printed without a harness pattern is quoted, has no pattern, and is still in its product source", () => {
  for (const entry of PRINTED_WITHOUT_PATTERN) {
    assert.ok(QUOTED.has(entry.quote), `${entry.quote} is no longer quoted by the wiki`);
    assert.ok(!HARNESS.matches(entry.quote), `${entry.quote} matches a harness pattern now, so it no longer needs its entry`);
    const texts = entry.sources.map(sourceText);
    const pieces = printedPieces(entry);
    for (const number of entry.quote.match(NUMBER) ?? []) {
      assert.ok(pieces.some((piece) => piece.includes(number)), `${number} of ${entry.quote} is not checked against its source`);
    }
    for (const piece of pieces) {
      assert.ok(entry.quote.includes(piece), `${piece} is not part of ${entry.quote}`);
      assert.ok(texts.some((text) => text.includes(piece)), `${entry.sources.join(", ")} no longer print ${piece} of ${entry.quote}`);
    }
  }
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
