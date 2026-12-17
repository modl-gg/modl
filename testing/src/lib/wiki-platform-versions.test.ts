import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { ARTIFACTS, BUNGEECORD_BUILD } from "./artifacts";
import { catalogFabricLoader } from "./fabric";
import { compareReleases, FABRIC_TARGETS, type FabricTarget } from "./fabric-targets";
import { LINES } from "./lines";
import { REPO_ROOT } from "./paths";

const FABRIC_PAGE = join(REPO_ROOT, "wiki", "Fabric.md");
const REQUIREMENTS_PAGE = join(REPO_ROOT, "wiki", "Requirements.md");
const VERSIONS_HEADER = "| Minecraft | Java | PacketEvents |";
const LEADING_NUMBER = /^\d+/;
const RELEASE = /\d+(?:\.\d+)+/g;
const VERSION = /\d+(?:\.\d+)*/g;
const SUPPORTED_TEXT = "optional";
const UNAVAILABLE_PREFIX = "not available";
const BROKEN_PREFIX = "do not install";
const LOADER_MENTION = /Fabric Loader (\d+(?:\.\d+)+)/g;
const TEST_TARGETS = /^Test targets: (.+)\.$/m;
const TARGET_SEPARATOR = "; ";
const VELOCITY = "Velocity";
const BUNGEECORD = "BungeeCord";

type PacketEvents = FabricTarget["packetEvents"];

interface VersionRow {
  minecraft: string;
  java: string;
  packetEvents: string;
}

type TestTargets = Record<string, string[]>;

function versionRows(markdown: string): VersionRow[] {
  const lines = markdown.split("\n");
  const header = lines.indexOf(VERSIONS_HEADER);
  assert.notEqual(header, -1, `wiki/Fabric.md has no table headed ${VERSIONS_HEADER}`);
  const rows: VersionRow[] = [];
  for (const line of lines.slice(header + 2)) {
    if (!line.startsWith("|")) break;
    const [minecraft, java, packetEvents, ...rest] = line.slice(1, -1).split("|").map((cell) => cell.trim());
    assert.ok(minecraft !== undefined && java !== undefined && packetEvents !== undefined && rest.length === 0, `malformed version row: ${line}`);
    rows.push({ minecraft, java, packetEvents });
  }
  return rows;
}

function describesPacketEvents(cell: string, packetEvents: PacketEvents): boolean {
  switch (packetEvents.support) {
    case "supported":
      return cell === SUPPORTED_TEXT;
    case "unavailable":
      return cell.startsWith(UNAVAILABLE_PREFIX);
    case "broken":
      return cell.startsWith(BROKEN_PREFIX) && (packetEvents.breaks.match(RELEASE) ?? []).every((release) => cell.includes(release));
  }
}

function loaderMentions(markdown: string): string[] {
  return [...markdown.matchAll(LOADER_MENTION)].map((match) => match[1] ?? "");
}

function sorted(targets: ReadonlyMap<string, ReadonlySet<string>>): TestTargets {
  return Object.fromEntries([...targets].sort(([left], [right]) => left.localeCompare(right)).map(([platform, versions]) => [platform, [...versions].sort(compareReleases)]));
}

function wikiTestTargets(markdown: string): TestTargets {
  const sentence = TEST_TARGETS.exec(markdown)?.[1];
  assert.ok(sentence !== undefined, "wiki/Requirements.md has no 'Test targets:' line");
  const targets = new Map<string, Set<string>>();
  for (const segment of sentence.split(TARGET_SEPARATOR)) {
    const [platform = "", ...rest] = segment.split(" ");
    targets.set(platform, new Set([...rest.join(" ").matchAll(VERSION)].map((match) => match[0])));
  }
  return sorted(targets);
}

function pinnedTestTargets(): TestTargets {
  const targets = new Map<string, Set<string>>();
  const add = (platform: string, version: string): void => {
    const versions = targets.get(platform) ?? new Set<string>();
    versions.add(version);
    targets.set(platform, versions);
  };
  for (const line of LINES) {
    add(line.paper.software, line.paper.minecraftVersion);
    if (line.velocity !== null) add(VELOCITY, ARTIFACTS[line.velocity].source.version);
  }
  add(BUNGEECORD, String(BUNGEECORD_BUILD));
  return sorted(targets);
}

await test("the Fabric version table of the wiki lists the Minecraft versions, Java, and PacketEvents support of targets.json", () => {
  const rows = versionRows(readFileSync(FABRIC_PAGE, "utf8"));

  assert.deepEqual(rows.map((row) => row.minecraft), FABRIC_TARGETS.map((target) => target.minecraft));
  for (const [index, target] of FABRIC_TARGETS.entries()) {
    const row = rows[index];
    assert.ok(row);
    assert.equal(LEADING_NUMBER.exec(row.java)?.[0], String(target.java), `Java for Minecraft ${target.minecraft}`);
    assert.ok(describesPacketEvents(row.packetEvents, target.packetEvents), `PacketEvents for Minecraft ${target.minecraft} is ${target.packetEvents.support}, but the wiki says: ${row.packetEvents}`);
  }
});

await test("a version row is read cell by cell after the table header", () => {
  const markdown = ["intro", VERSIONS_HEADER, "|---|---|---|", "| 1.20.1 | 17 (21 for `embedded`) | not available |", "| 26.2 | 25 | optional |", "", "| 9 | 9 | 9 |"].join("\n");
  assert.deepEqual(versionRows(markdown), [
    { minecraft: "1.20.1", java: "17 (21 for `embedded`)", packetEvents: "not available" },
    { minecraft: "26.2", java: "25", packetEvents: "optional" },
  ]);
});

await test("a broken PacketEvents range is described only when the wiki names its versions", () => {
  const broken: PacketEvents = { support: "broken", breaks: ">=2.14.0 <=2.15.1", reason: "crashes" };
  assert.ok(describesPacketEvents("do not install: PacketEvents 2.14.0 to 2.15.1 crash at start", broken));
  assert.ok(!describesPacketEvents("do not install: PacketEvents 2.15.1 and older crash at start", broken));
  assert.ok(!describesPacketEvents("optional", broken));
});

await test("every Fabric Loader version the Fabric page names is the one modl builds and tests against", () => {
  const mentions = loaderMentions(readFileSync(FABRIC_PAGE, "utf8"));
  assert.ok(mentions.length > 0, "wiki/Fabric.md names no Fabric Loader version");
  for (const mention of mentions) assert.equal(mention, catalogFabricLoader());
});

await test("the test targets of the requirements page are the servers and proxies the harness lines pin", () => {
  assert.deepEqual(wikiTestTargets(readFileSync(REQUIREMENTS_PAGE, "utf8")), pinnedTestTargets());
});

await test("a test targets line is read per platform", () => {
  const markdown = "Intro.\n\nTest targets: Paper 26.4, 1.21.11, and 1.8.8; Folia 26.3 (the newest Folia); Velocity 4.4.0 and 3.5.1; BungeeCord build 2118.\n";
  assert.deepEqual(wikiTestTargets(markdown), {
    BungeeCord: ["2118"],
    Folia: ["26.3"],
    Paper: ["1.8.8", "1.21.11", "26.4"],
    Velocity: ["3.5.1", "4.4.0"],
  });
});
