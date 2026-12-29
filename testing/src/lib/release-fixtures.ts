import { createPrivateKey, createPublicKey, createHash, generateKeyPairSync, sign, type KeyObject } from "node:crypto";
import { copyFileSync, cpSync, existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from "node:fs";
import { basename, join, posix } from "node:path";
import { readJarEntry } from "./jar";
import { runInJdkContainer } from "./docker/jdk-container";
import type { Logger } from "./log";
import { MOD_LOADERS, type ModLoaderId } from "./server/mod-targets";
import { GRADLE_WRAPPER, REPO_ROOT, SOURCE_DIR, UPDATE_FIXTURE_DIR } from "./paths";
import { runProcess } from "./process";
import { productVersion, requireModJar, requirePluginJar, requireServerJar } from "./product";
import { replaceSharedFile } from "./docker/shared-files";
import { filesBelow, readTextFile, removePath, sha256OfFile, sourceDigest, writeText } from "./util";

export const RELEASE_NAMES = ["base", "patch", "broken", "broken-plugin", "minor", "broken-minor"] as const;
export type ReleaseName = (typeof RELEASE_NAMES)[number];

export const ENVELOPE_FILE = "modl-release.json";

export interface ReleaseFixture {
  version: string;
  directory: string;
  server: string;
  embedded: string;
  plugin: string;
  mods: Readonly<Record<ModLoaderId, string>>;
  envelope: string;
}

const BUILD_TIMEOUT_MS = 1_800_000;
const MANIFEST_TIMEOUT_MS = 600_000;
const JAR_TOOL_TIMEOUT_MS = 300_000;
const WORK_MOUNT = "/work";
const PRIVATE_KEY_FILE = join(UPDATE_FIXTURE_DIR, "release-key.pem");
const PUBLIC_KEYS_FILE = join(UPDATE_FIXTURE_DIR, "release-keys.txt");
const POLICY_FILE = join(UPDATE_FIXTURE_DIR, "release-policy.properties");
const MANIFEST_DIR = join(UPDATE_FIXTURE_DIR, "manifests");
const READY_FILE = join(UPDATE_FIXTURE_DIR, "ready.txt");
const KEY_ID_LENGTH = 16;
const FIXTURE_KEY_ROLE = "recovery";
const FIXTURE_COMMIT = "0".repeat(40);
const FIXTURE_DIGEST = `sha256:${"0".repeat(64)}`;
const FIXTURE_PUBLISHED_AT = "2026-01-01T00:00:00Z";
const FIXTURE_IMAGE = "ghcr.io/modl-gg/modl";
const DIALECTS = ["sqlite", "mysql", "postgresql"] as const;
const BROKEN_MIGRATION = "V9000__broken_release.sql";
const PAYLOAD_PIN = "modl-server/payload.txt";
const DEFAULT_LOCALE = "gg/modl/minecraft/core/locale/en_US.yml";
const NOT_A_LOCALE = "broken test release\n";
const FAILS_ONLY_ON_AN_EXISTING_INSTANCE = [
  "CREATE TABLE modl_broken_release (id INTEGER NOT NULL CHECK (id > 0));",
  "INSERT INTO modl_broken_release SELECT 0 FROM modl_instance;",
  "",
].join("\n");

export function releaseVersion(name: ReleaseName): string {
  const product = productVersion();
  const [major, minor, patch] = product.split(/[.-]/, 3).map(Number);
  if (major === undefined || minor === undefined || patch === undefined) throw new Error(`modl.version ${product} is not MAJOR.MINOR.PATCH`);
  switch (name) {
    case "base":
      return `${major}.${minor}.${patch}`;
    case "patch":
    case "broken":
    case "broken-plugin":
      return `${major}.${minor}.${patch + 1}`;
    case "minor":
    case "broken-minor":
      return `${major}.${minor + 1}.0`;
  }
}

export function installedProductVersion(updateFixture: boolean): string {
  return updateFixture ? releaseVersion("base") : productVersion();
}

export function releaseFixture(name: ReleaseName): ReleaseFixture {
  const version = releaseVersion(name);
  const directory = join(UPDATE_FIXTURE_DIR, name);
  return {
    version,
    directory,
    server: join(directory, `modl-server-${version}.jar`),
    embedded: join(directory, `modl-embedded-${version}.zip`),
    plugin: join(directory, `modl-${version}.jar`),
    mods: {
      fabric: join(directory, `modl-fabric-${version}.jar`),
      neoforge: join(directory, `modl-neoforge-${version}.jar`),
      forge: join(directory, `modl-forge-${version}.jar`),
    },
    envelope: join(directory, ENVELOPE_FILE),
  };
}

export function serverSoftwareFiles(fixture: ReleaseFixture): string[] {
  return [fixture.plugin, ...Object.values(fixture.mods)];
}

export function releaseFiles(fixture: ReleaseFixture): string[] {
  return [fixture.server, fixture.embedded, ...serverSoftwareFiles(fixture), fixture.envelope];
}

function signingKey(): KeyObject {
  if (existsSync(PRIVATE_KEY_FILE)) return createPrivateKey(readFileSync(PRIVATE_KEY_FILE));
  const { privateKey } = generateKeyPairSync("ed25519");
  writeFileSync(PRIVATE_KEY_FILE, privateKey.export({ type: "pkcs8", format: "pem" }), { mode: 0o600 });
  return privateKey;
}

function publicKeyDer(privateKey: KeyObject): Buffer {
  return createPublicKey(privateKey).export({ type: "spki", format: "der" });
}

function releaseKeysFile(publicKey: Buffer): string {
  return `${FIXTURE_KEY_ROLE} ${publicKey.toString("base64")}\n`;
}

export function fixtureSources(): string[] {
  const buildLogic = join(REPO_ROOT, "build-logic", "src", "main", "kotlin");
  return [
    join(SOURCE_DIR, "lib", "release-fixtures.ts"),
    join(buildLogic, "modl.release.gradle.kts"),
    ...filesBelow(join(buildLogic, "gg", "modl", "build", "release")),
    ...filesBelow(join(REPO_ROOT, "libs", "update-protocol", "src", "tool")),
  ];
}

async function fixtureInputs(keysFile: string): Promise<string> {
  const jars = await Promise.all([requirePluginJar(), requireServerJar(), ...MOD_LOADERS.map(requireModJar)].map(sha256OfFile));
  return [productVersion(), ...RELEASE_NAMES.map((name) => releaseVersion(name)), keysFile.trim(), ...jars, sourceDigest(fixtureSources())].join("\n");
}

function releaseProperties(fixture: ReleaseFixture): string[] {
  return [`-Pmodl.version=${fixture.version}`, `-Pmodl.releaseKeysFile=${PUBLIC_KEYS_FILE}`, `-Pmodl.releasePolicy=${POLICY_FILE}`];
}

async function buildRelease(name: ReleaseName, logger: Logger): Promise<void> {
  const fixture = releaseFixture(name);
  logger.info(`building the ${name} test release ${fixture.version}`);
  const args = ["dist", ...releaseProperties(fixture), `-Pmodl.distDir=${fixture.directory}`];
  await runProcess(GRADLE_WRAPPER, args, { cwd: REPO_ROOT, timeoutMs: BUILD_TIMEOUT_MS });
}

async function jarTool(workdir: string, args: string[], subdirectory = "."): Promise<void> {
  await runInJdkContainer({
    workdir: posix.join(WORK_MOUNT, subdirectory),
    volumes: [`${workdir}:${WORK_MOUNT}`],
    command: ["jar", ...args],
    timeoutMs: JAR_TOOL_TIMEOUT_MS,
  });
}

function writeBrokenMigration(classesRoot: string): void {
  for (const dialect of DIALECTS) {
    writeText(join(classesRoot, "db", "migration", dialect, BROKEN_MIGRATION), FAILS_ONLY_ON_AN_EXISTING_INSTANCE);
  }
}

async function reindex(payload: string, library: string): Promise<void> {
  const indexFile = join(payload, "index.txt");
  const file = join(payload, "lib", library);
  const line = `packed ${await sha256OfFile(file)} ${statSync(file).size} ${library}`;
  const lines = readFileSync(indexFile, "utf8").split("\n");
  const index = lines.findIndex((entry) => entry.startsWith("packed ") && entry.endsWith(` ${library}`));
  if (index < 0) throw new Error(`${indexFile} does not pack ${library}`);
  lines[index] = line;
  writeText(indexFile, lines.join("\n"));
}

async function replaceInServerSoftware(work: string, release: ReleaseFixture, entry: string, content: string): Promise<void> {
  writeText(join(work, "replacement", entry), content);
  for (const file of serverSoftwareFiles(release)) {
    const copy = basename(file);
    copyFileSync(file, join(work, copy));
    await jarTool(work, ["--update", "--file", copy, "-C", "replacement", entry]);
    copyFileSync(join(work, copy), file);
  }
}

async function pinOf(release: ReleaseFixture): Promise<string> {
  const pin = await readJarEntry(release.plugin, PAYLOAD_PIN);
  if (pin === null) throw new Error(`${release.plugin} has no ${PAYLOAD_PIN}`);
  return pin
    .replace(/^sha256 .*$/m, `sha256 ${await sha256OfFile(release.embedded)}`)
    .replace(/^size .*$/m, `size ${String(statSync(release.embedded).size)}`);
}

async function deriveRelease(name: ReleaseName, source: ReleaseName, change: (work: string, release: ReleaseFixture) => Promise<void>): Promise<void> {
  const release = releaseFixture(name);
  const work = join(UPDATE_FIXTURE_DIR, "breaking");
  removePath(work);
  removePath(release.directory);
  mkdirSync(work, { recursive: true });
  cpSync(releaseFixture(source).directory, release.directory, { recursive: true });
  await change(work, release);
  removePath(work);
}

async function breakPlugin(work: string, release: ReleaseFixture): Promise<void> {
  await replaceInServerSoftware(work, release, DEFAULT_LOCALE, NOT_A_LOCALE);
}

async function breakPanel(work: string, release: ReleaseFixture): Promise<void> {
  mkdirSync(join(work, "payload"), { recursive: true });
  copyFileSync(release.server, join(work, "server.jar"));
  copyFileSync(release.embedded, join(work, "embedded.zip"));
  writeBrokenMigration(join(work, "boot", "BOOT-INF", "classes"));
  writeBrokenMigration(join(work, "plain"));
  await jarTool(work, ["--update", "--file", "server.jar", "-C", "boot", "BOOT-INF"]);
  await jarTool(work, ["--extract", "--file", "../embedded.zip"], "payload");
  const library = `modl-server-${release.version}-plain.jar`;
  await jarTool(work, ["--update", "--file", `payload/lib/${library}`, "-C", "plain", "db"]);
  await reindex(join(work, "payload"), library);
  await jarTool(work, ["--create", "--no-manifest", "--file", "rebuilt.zip", "-C", "payload", "."]);
  copyFileSync(join(work, "server.jar"), release.server);
  copyFileSync(join(work, "rebuilt.zip"), release.embedded);
  await replaceInServerSoftware(work, release, PAYLOAD_PIN, await pinOf(release));
}

async function writeManifest(name: ReleaseName): Promise<Buffer> {
  const fixture = releaseFixture(name);
  const manifest = join(MANIFEST_DIR, `${name}.json`);
  const args = [
    "releaseManifest",
    ...releaseProperties(fixture),
    `-Pmodl.releaseArtifacts=${fixture.directory}`,
    `-Pmodl.releaseManifestFile=${manifest}`,
    `-Pmodl.releaseCommit=${FIXTURE_COMMIT}`,
    `-Pmodl.releasePublishedAt=${FIXTURE_PUBLISHED_AT}`,
    `-Pmodl.releaseImageRepository=${FIXTURE_IMAGE}`,
    `-Pmodl.releaseImageDigest=${FIXTURE_DIGEST}`,
  ];
  await runProcess(GRADLE_WRAPPER, args, { cwd: REPO_ROOT, timeoutMs: MANIFEST_TIMEOUT_MS });
  return readFileSync(manifest);
}

async function signRelease(name: ReleaseName, privateKey: KeyObject): Promise<void> {
  const payload = await writeManifest(name);
  const envelope = {
    format: 1,
    keyId: createHash("sha256").update(publicKeyDer(privateKey)).digest("hex").slice(0, KEY_ID_LENGTH),
    payload: payload.toString("base64"),
    signature: sign(null, payload, privateKey).toString("base64"),
  };
  writeText(releaseFixture(name).envelope, JSON.stringify(envelope));
}

export async function prepareReleaseFixtures(logger: Logger): Promise<void> {
  mkdirSync(UPDATE_FIXTURE_DIR, { recursive: true });
  const privateKey = signingKey();
  const keysFile = releaseKeysFile(publicKeyDer(privateKey));
  const inputs = await fixtureInputs(keysFile);
  if (readTextFile(READY_FILE) === inputs) return;
  removePath(READY_FILE);
  writeText(PUBLIC_KEYS_FILE, keysFile);
  writeText(POLICY_FILE, `critical=false\nminUpgradeFrom=${releaseVersion("base")}\n`);
  for (const name of ["minor", "patch", "base"] as const) await buildRelease(name, logger);
  await deriveRelease("broken", "patch", breakPanel);
  await deriveRelease("broken-plugin", "patch", breakPlugin);
  await deriveRelease("broken-minor", "minor", breakPanel);
  for (const name of RELEASE_NAMES) await signRelease(name, privateKey);
  writeText(READY_FILE, inputs);
}

export interface ActiveRelease {
  server: string;
  plugin: string;
  mod: string | null;
}

export function activeServerJar(directory: string): string {
  return join(directory, "modl-server.jar");
}

export async function activateBaseRelease(directory: string, loader: ModLoaderId | null): Promise<ActiveRelease> {
  const active: ActiveRelease = {
    server: activeServerJar(directory),
    plugin: join(directory, "modl.jar"),
    mod: loader === null ? null : join(directory, `modl-${loader}.jar`),
  };
  const base = releaseFixture("base");
  mkdirSync(directory, { recursive: true });
  await replaceSharedFile(base.server, active.server);
  await replaceSharedFile(base.plugin, active.plugin);
  if (loader !== null && active.mod !== null) await replaceSharedFile(base.mods[loader], active.mod);
  return active;
}
