import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { z } from './zod.ts';

const REPOSITORY_ROOT = new URL('../../../../', import.meta.url);
const FABRIC_PAGE = fileURLToPath(new URL('wiki/Fabric.md', REPOSITORY_ROOT));
const REQUIREMENTS_PAGE = fileURLToPath(new URL('wiki/Requirements.md', REPOSITORY_ROOT));
const VERSION_CATALOG = fileURLToPath(new URL('gradle/libs.versions.toml', REPOSITORY_ROOT));
const FABRIC_TARGETS = fileURLToPath(new URL('minecraft/platforms/fabric/targets.json', REPOSITORY_ROOT));
const VERSIONS_HEADER = '| Minecraft | Java | PacketEvents |';
const LEADING_NUMBER = /^\d+/;
const RELEASE = /\d+(?:\.\d+)+/g;
const SUPPORTED_TEXT = 'optional';
const UNAVAILABLE_PREFIX = 'not available';
const BROKEN_PREFIX = 'do not install';
const LOADER_CATALOG_ENTRY = /^fabric-loader\s*=\s*"([^"]+)"/m;
const LOADER_MENTION = /Fabric Loader (\d+(?:\.\d+)+)/g;
const TESTED_FABRIC_VERSIONS = /\bFabric ((?:\d+(?:\.\d+)+, )+and \d+(?:\.\d+)+);/;
const SERIAL_SEPARATOR = /, (?:and )?/;

const packetEventsSchema = z.discriminatedUnion('support', [
  z.object({ support: z.literal('supported') }),
  z.object({ support: z.literal('unavailable') }),
  z.object({ support: z.literal('broken'), breaks: z.string().min(1) }),
]);

const targetsSchema = z.object({
  targets: z.array(z.object({ minecraft: z.string().min(1), java: z.number().int().positive(), packetEvents: packetEventsSchema })),
});

type PacketEvents = z.infer<typeof packetEventsSchema>;

interface VersionRow {
  minecraft: string;
  java: string;
  packetEvents: string;
}

function versionRows(markdown: string): VersionRow[] {
  const lines = markdown.split('\n');
  const header = lines.indexOf(VERSIONS_HEADER);
  assert.notEqual(header, -1, `wiki/Fabric.md has no table headed ${VERSIONS_HEADER}`);
  const rows: VersionRow[] = [];
  for (const line of lines.slice(header + 2)) {
    if (!line.startsWith('|')) break;
    const [minecraft, java, packetEvents, ...rest] = line.slice(1, -1).split('|').map((cell) => cell.trim());
    assert.ok(minecraft !== undefined && java !== undefined && packetEvents !== undefined && rest.length === 0, `malformed version row: ${line}`);
    rows.push({ minecraft, java, packetEvents });
  }
  return rows;
}

function describesPacketEvents(cell: string, packetEvents: PacketEvents): boolean {
  switch (packetEvents.support) {
    case 'supported':
      return cell === SUPPORTED_TEXT;
    case 'unavailable':
      return cell.startsWith(UNAVAILABLE_PREFIX);
    case 'broken':
      return cell.startsWith(BROKEN_PREFIX) && (packetEvents.breaks.match(RELEASE) ?? []).every((release) => cell.includes(release));
  }
}

function readTargets(): z.infer<typeof targetsSchema>['targets'] {
  return targetsSchema.parse(JSON.parse(readFileSync(FABRIC_TARGETS, 'utf8'))).targets;
}

function catalogLoaderVersion(): string {
  const version = LOADER_CATALOG_ENTRY.exec(readFileSync(VERSION_CATALOG, 'utf8'))?.[1];
  assert.ok(version !== undefined, 'gradle/libs.versions.toml has no fabric-loader version');
  return version;
}

function loaderMentions(markdown: string): string[] {
  return [...markdown.matchAll(LOADER_MENTION)].map((match) => match[1] ?? '');
}

function testedFabricVersions(markdown: string): string[] {
  const list = TESTED_FABRIC_VERSIONS.exec(markdown)?.[1];
  assert.ok(list !== undefined, 'wiki/Requirements.md names no tested Fabric versions');
  return list.split(SERIAL_SEPARATOR);
}

await test('the Fabric version table of the wiki lists the Minecraft versions, Java, and PacketEvents support of targets.json', () => {
  const targets = readTargets();
  const rows = versionRows(readFileSync(FABRIC_PAGE, 'utf8'));

  assert.deepEqual(rows.map((row) => row.minecraft), targets.map((target) => target.minecraft));
  for (const [index, target] of targets.entries()) {
    const row = rows[index];
    assert.ok(row);
    assert.equal(LEADING_NUMBER.exec(row.java)?.[0], String(target.java), `Java for Minecraft ${target.minecraft}`);
    assert.ok(describesPacketEvents(row.packetEvents, target.packetEvents), `PacketEvents for Minecraft ${target.minecraft} is ${target.packetEvents.support}, but the wiki says: ${row.packetEvents}`);
  }
});

await test('a version row is read cell by cell after the table header', () => {
  const markdown = ['intro', VERSIONS_HEADER, '|---|---|---|', '| 1.20.1 | 17 (21 for `embedded`) | not available |', '| 26.2 | 25 | optional |', '', '| 9 | 9 | 9 |'].join('\n');
  assert.deepEqual(versionRows(markdown), [
    { minecraft: '1.20.1', java: '17 (21 for `embedded`)', packetEvents: 'not available' },
    { minecraft: '26.2', java: '25', packetEvents: 'optional' },
  ]);
});

await test('a broken PacketEvents range is described only when the wiki names its versions', () => {
  const broken: PacketEvents = { support: 'broken', breaks: '>=2.14.0 <=2.15.1' };
  assert.ok(describesPacketEvents('do not install: PacketEvents 2.14.0 to 2.15.1 crash at start', broken));
  assert.ok(!describesPacketEvents('do not install: PacketEvents 2.15.1 and older crash at start', broken));
  assert.ok(!describesPacketEvents('optional', broken));
});

await test('every Fabric Loader version the Fabric page names is the one modl builds and tests against', () => {
  const mentions = loaderMentions(readFileSync(FABRIC_PAGE, 'utf8'));
  assert.ok(mentions.length > 0, 'wiki/Fabric.md names no Fabric Loader version');
  for (const mention of mentions) assert.equal(mention, catalogLoaderVersion());
});

await test('the test targets of the requirements page list every Minecraft version of targets.json', () => {
  assert.deepEqual(testedFabricVersions(readFileSync(REQUIREMENTS_PAGE, 'utf8')), readTargets().map((target) => target.minecraft));
});

await test('a serial list of Fabric versions is split into its versions', () => {
  assert.deepEqual(testedFabricVersions('Test targets: Paper 26.4; Fabric 1.20.1, 1.21.11, and 26.4; Velocity 4.4.0.'), ['1.20.1', '1.21.11', '26.4']);
});
