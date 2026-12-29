import { randomUUID } from "node:crypto";
import { createWriteStream, existsSync, mkdirSync, readdirSync, renameSync, rmSync } from "node:fs";
import { copyFile } from "node:fs/promises";
import { join } from "node:path";
import { Readable } from "node:stream";
import { pipeline } from "node:stream/promises";
import { isDeepStrictEqual } from "node:util";
import { z } from "zod";
import { requestSignal } from "./cancellation";
import { FABRIC_ARTIFACTS, fabricTargetArtifacts } from "./server/fabric-artifacts";
import { FORGE_FAMILY_ARTIFACTS, forgeFamilyTargetArtifacts } from "./server/forge-artifacts";
import { MOD_LOADER_NAMES } from "./server/mod-targets";
import type { Logger } from "./log";
import { packetEventsPin } from "./server/packetevents-artifacts";
import { ARTIFACT_DIR } from "./paths";
import { settings } from "./settings";
import { processExists, sha256OfFile } from "./util";
import { VOICE_ARTIFACTS } from "./voice/artifacts";

type FillProject = "paper" | "folia" | "velocity";

export const SOFTWARE_NAMES = {
  paper: "Paper",
  folia: "Folia",
  velocity: "Velocity",
  bungeecord: "BungeeCord",
  ...MOD_LOADER_NAMES,
} as const;

interface FillSource {
  kind: "fill";
  project: FillProject;
  version: string;
  build: number;
}

type ArtifactSource = FillSource | { kind: "url"; url: string };

export interface ArtifactPin {
  file: string;
  version: string;
  sha256: string;
  source: ArtifactSource;
}

export interface ServerPin extends ArtifactPin {
  java: number;
}

export interface FillPin extends ServerPin {
  source: FillSource;
}

function fillPin(project: FillProject, version: string, build: number, java: number, sha256: string): FillPin {
  return { file: `${project}-${version}-${build}.jar`, version: `${version}-${build}`, sha256, java, source: { kind: "fill", project, version, build } };
}

function urlPin(file: string, version: string, url: string, sha256: string): ArtifactPin {
  return { file, version, sha256, source: { kind: "url", url } };
}

export const BUNGEECORD_BUILD = 2118;

export const ARTIFACTS = {
  paperLatest: fillPin("paper", "26.4", 66, 25, "e5fc7968d3f398c7d1a14de363a4d10863156746ddf117740ee20b6587e5d480"),
  paper121: fillPin("paper", "1.21.11", 132, 21, "5ffef465eeeb5f2a3c23a24419d97c51afd7dbb4923ff42df9a3f58bba1ccfba"),
  paperLegacy: fillPin("paper", "1.8.8", 445, 8, "7ff6d2cec671ef0d95b3723b5c92890118fb882d73b7f8fa0a2cd31d97c55f86"),
  foliaLatest: fillPin("folia", "26.3", 31, 25, "c6c4db65d72cad13f3c6b3ebb994298c787db4b71e849ce44153876b349a086e"),
  velocityLatest: fillPin("velocity", "4.4.0", 1, 25, "4a0961a649e969fb900b34402d4433dc8dc6e76b17f3b0b8e6c6f984e421c7ea"),
  velocity121: fillPin("velocity", "3.5.1", 615, 21, "b4e3164df5377346854dc6cb9e6a78022b1946ff69e89676313f5f6f1c6f0fb3"),
  get packeteventsSpigot(): ArtifactPin {
    return packetEventsPin("spigot");
  },
  get packeteventsVelocity(): ArtifactPin {
    return packetEventsPin("velocity");
  },
  get packeteventsBungeecord(): ArtifactPin {
    return packetEventsPin("bungeecord");
  },
  get packeteventsFabric(): ArtifactPin {
    return packetEventsPin("fabric");
  },
  advancedban: urlPin(
    "AdvancedBan-Bundle-2.3.0-RELEASE.jar",
    "2.3.0",
    "https://github.com/DevLeoko/AdvancedBan/releases/download/v2.3.0/AdvancedBan-Bundle-2.3.0-RELEASE.jar",
    "7b4965adab8a8110e28fcc14603be7148273c2e543014d915ddf44a639031dd8",
  ),
  libertybans: urlPin(
    "LibertyBans_Release-1.1.4.jar",
    "1.1.4",
    "https://github.com/A248/LibertyBans/releases/download/1.1.4/LibertyBans_Release-1.1.4.jar",
    "57303df011ff49747856af4ed818546f19b5dd84b8c627a6666431d0df962634",
  ),
  libertybansImplementation: urlPin(
    "bans-download-1.1.4.jar",
    "1.1.4",
    "https://dl.cloudsmith.io/public/anand-beh/affero-gpl3/maven/space/arim/libertybans/bans-download/1.1.4/bans-download-1.1.4.jar",
    "db9bcb3767439fff989045606e787e7bec446f0d703097c02991269d55e5c846",
  ),
  banmanager: urlPin(
    "BanManagerBukkit-7.11.0.jar",
    "7.11.0",
    "https://github.com/BanManagement/BanManager/releases/download/v7.11.0/BanManagerBukkit.jar",
    "e26f7c6189954a6182643d76809baaf656a146d6aeee28a079d08400d29aff24",
  ),
  banmanagerBungeecord: urlPin(
    "BanManagerBungeeCord-7.11.0.jar",
    "7.11.0",
    "https://github.com/BanManagement/BanManager/releases/download/v7.11.0/BanManagerBungeeCord.jar",
    "eaac6d2f16b995f4f80c37c04007e858c612510338e24ea15c32c5414fc56070",
  ),
  banmanagerVelocity: urlPin(
    "BanManagerVelocity-7.11.0.jar",
    "7.11.0",
    "https://github.com/BanManagement/BanManager/releases/download/v7.11.0/BanManagerVelocity.jar",
    "96c5e95b373018ae681f92cd7e5a6214767db9465f94aea35f380e31b54b274a",
  ),
  bansystemArchive: urlPin(
    "BanSystem-3.1.zip",
    "3.1",
    "https://github.com/antisocialtobi/BanSystem-v2/releases/download/v3.1/BanSystem-3.1.zip",
    "e604e9b0ebe07894de6a4aeddc1abe77e504536c7a6a7847daa4e6278afedca8",
  ),
  floodgateVelocity: urlPin(
    "floodgate-velocity-2.2.5-141.jar",
    "2.2.5 build 141",
    "https://download.geysermc.org/v2/projects/floodgate/versions/2.2.5/builds/141/downloads/velocity",
    "649835022de37ff09255fc626d4bfe7bc2a3b926d07b0dfaf1f51e12bf37001d",
  ),
  floodgateBungeecord: urlPin(
    "floodgate-bungee-2.2.5-141.jar",
    "2.2.5 build 141",
    "https://download.geysermc.org/v2/projects/floodgate/versions/2.2.5/builds/141/downloads/bungee",
    "ba79b19048e1255201ed886af5b437038d428e6e673d9756a8704235473c1544",
  ),
  essentials: urlPin(
    "EssentialsX-2.22.0.jar",
    "2.22.0",
    "https://github.com/EssentialsX/Essentials/releases/download/2.22.0/EssentialsX-2.22.0.jar",
    "bda4685105977fca2e209820a9f0ad24275bd103390a03236f38e59bfdac58e6",
  ),
  viaversion: urlPin(
    "ViaVersion-5.13.0.jar",
    "5.13.0",
    "https://github.com/ViaVersion/ViaVersion/releases/download/5.13.0/ViaVersion-5.13.0.jar",
    "ee701c51831df6a3e448fcbd25524c44a91fda0f5ce43b05cc4fe384c44f0c6f",
  ),
  viabackwards: urlPin(
    "ViaBackwards-5.13.0.jar",
    "5.13.0",
    "https://github.com/ViaVersion/ViaBackwards/releases/download/5.13.0/ViaBackwards-5.13.0.jar",
    "29bf2a19ea4cb32029694053646fb4f60cddf71987394c1fd6e48444854bc0bf",
  ),
  viarewind: urlPin(
    "ViaRewind-4.2.1.jar",
    "4.2.1",
    "https://github.com/ViaVersion/ViaRewind/releases/download/4.2.1/ViaRewind-4.2.1.jar",
    "6a3e948325025d521c881fc1be55aca4069ad58e1e8eca00aea90f0c2d4f74a6",
  ),
  bungeecord: {
    file: `bungeecord-${String(BUNGEECORD_BUILD)}.jar`,
    version: `26.1-R0.1-SNAPSHOT build ${String(BUNGEECORD_BUILD)}`,
    sha256: "e345262275e266c2750a1df9ff141b133da7321ac0e9d5a4769237fcafbfa779",
    java: 17,
    source: {
      kind: "url",
      url: `https://github.com/SpigotMC/BungeeCord/releases/download/build/b${String(BUNGEECORD_BUILD)}/BungeeCord.jar`,
    },
  },
  ...FABRIC_ARTIFACTS,
  ...FORGE_FAMILY_ARTIFACTS,
  ...VOICE_ARTIFACTS,
} as const satisfies Record<string, ArtifactPin | ServerPin>;

export type ArtifactId = keyof typeof ARTIFACTS;

export function isArtifactId(value: string): value is ArtifactId {
  return Object.hasOwn(ARTIFACTS, value);
}

export const ARTIFACT_IDS: readonly ArtifactId[] = Object.keys(ARTIFACTS).filter(isArtifactId);

export type PaperArtifactId = Extract<ArtifactId, `paper${string}` | `folia${string}`>;

export type VelocityArtifactId = Extract<ArtifactId, `velocity${string}`>;

export type ProxyArtifactId = VelocityArtifactId | "bungeecord";

export type ArtifactRef = ArtifactId | ArtifactPin;

function pinOf(ref: ArtifactRef): ArtifactPin {
  return typeof ref === "string" ? ARTIFACTS[ref] : ref;
}

export function distinctPins(pins: readonly ArtifactPin[]): ArtifactPin[] {
  const byFile = new Map<string, ArtifactPin>();
  for (const pin of pins) {
    const known = byFile.get(pin.file);
    if (known !== undefined && !isDeepStrictEqual(known, pin)) {
      throw new Error(`two different artifact pins share the cache file ${pin.file}; give one a distinct file name`);
    }
    byFile.set(pin.file, pin);
  }
  return [...byFile.values()];
}

export function knownArtifacts(): ArtifactPin[] {
  return distinctPins([...ARTIFACT_IDS.map(pinOf), ...fabricTargetArtifacts(), ...forgeFamilyTargetArtifacts()]);
}

export function artifactPath(ref: ArtifactRef): string {
  return join(ARTIFACT_DIR, pinOf(ref).file);
}

const fillBuildSchema = z.object({
  downloads: z
    .record(z.string(), z.object({ url: z.string().optional(), checksums: z.object({ sha256: z.string().optional() }).optional() }))
    .optional(),
});

async function resolveDownloadUrl(pin: ArtifactPin): Promise<string> {
  if (pin.source.kind === "url") return pin.source.url;
  const { project, version, build } = pin.source;
  const endpoint = `https://fill.papermc.io/v3/projects/${project}/versions/${version}/builds/${build}`;
  const response = await fetch(endpoint, {
    headers: { "User-Agent": settings().userAgent, Accept: "application/json" },
    signal: requestSignal(30_000),
  });
  if (!response.ok) throw new Error(`PaperMC Fill ${endpoint} returned ${response.status}`);
  const serverDownload = fillBuildSchema.parse(await response.json()).downloads?.["server:default"];
  if (!serverDownload?.url) throw new Error(`PaperMC Fill ${endpoint} has no server:default download`);
  const reported = serverDownload.checksums?.sha256;
  if (reported !== pin.sha256) {
    throw new Error(`PaperMC Fill reports sha256 ${reported ?? "none"} for ${pin.file}, pinned ${pin.sha256}`);
  }
  return serverDownload.url;
}

async function download(url: string, destination: string): Promise<void> {
  const response = await fetch(url, {
    headers: { "User-Agent": settings().userAgent },
    redirect: "follow",
    signal: requestSignal(600_000),
  });
  if (!response.ok || !response.body) throw new Error(`download of ${url} failed: HTTP ${response.status}`);
  await pipeline(Readable.fromWeb(response.body), createWriteStream(destination));
}

async function matchesPin(file: string, pin: ArtifactPin): Promise<boolean> {
  return existsSync(file) && (await sha256OfFile(file)) === pin.sha256;
}

const PARTIAL_SUFFIX = /^\.(?:(\d+)\.[0-9a-f-]+\.)?part$/;

function isAbandonedPartial(file: string, artifactFile: string): boolean {
  if (!file.startsWith(artifactFile)) return false;
  const match = PARTIAL_SUFFIX.exec(file.slice(artifactFile.length));
  if (!match) return false;
  const owner = match[1];
  return owner === undefined || !processExists(Number(owner));
}

function removeAbandonedPartials(pin: ArtifactPin): void {
  for (const file of readdirSync(ARTIFACT_DIR)) {
    if (isAbandonedPartial(file, pin.file)) rmSync(join(ARTIFACT_DIR, file), { force: true });
  }
}

async function installVerified(pin: ArtifactPin, destination: string, write: (temporary: string) => Promise<void>): Promise<void> {
  const temporary = `${destination}.${String(process.pid)}.${randomUUID()}.part`;
  try {
    await write(temporary);
    const actual = await sha256OfFile(temporary);
    if (actual !== pin.sha256) throw new Error(`sha256 mismatch for ${pin.file}: got ${actual}, pinned ${pin.sha256}`);
    renameSync(temporary, destination);
  } finally {
    rmSync(temporary, { force: true });
  }
}

async function seedFromDirectory(pin: ArtifactPin, destination: string): Promise<boolean> {
  const seedDir = settings().artifactSeedDir;
  if (!seedDir) return false;
  const candidate = join(seedDir, pin.file);
  if (!(await matchesPin(candidate, pin))) return false;
  await installVerified(pin, destination, async (temporary) => copyFile(candidate, temporary));
  return true;
}

export async function ensureArtifact(ref: ArtifactRef, logger: Logger): Promise<string> {
  const pin = pinOf(ref);
  const destination = artifactPath(pin);
  mkdirSync(ARTIFACT_DIR, { recursive: true });
  removeAbandonedPartials(pin);
  if (await matchesPin(destination, pin)) return destination;
  if (await seedFromDirectory(pin, destination)) {
    logger.info(`seeded ${pin.file} from ${settings().artifactSeedDir ?? ""}`);
    return destination;
  }
  logger.info(`downloading ${pin.file}`);
  const url = await resolveDownloadUrl(pin);
  await installVerified(pin, destination, async (temporary) => download(url, temporary));
  return destination;
}

export async function ensureArtifacts(refs: readonly ArtifactRef[], logger: Logger): Promise<void> {
  await Promise.all(refs.map(async (ref) => ensureArtifact(ref, logger)));
}

export function jarsUnder(directory: string): string[] {
  if (!existsSync(directory)) return [];
  return readdirSync(directory, { recursive: true, encoding: "utf8" })
    .filter((file) => file.endsWith(".jar"))
    .map((file) => join(directory, file));
}

const CACHED_ARTIFACT = /\.(?:jar|zip)$/;

export function supersededFiles(present: readonly string[], pinned: readonly string[]): string[] {
  const named = new Set(pinned);
  return present.filter((file) => CACHED_ARTIFACT.test(file) && !named.has(file));
}

export function removeSupersededArtifacts(logger: Logger): void {
  const pinned = knownArtifacts().map((pin) => pin.file);
  const present = readdirSync(ARTIFACT_DIR, { withFileTypes: true }).filter((entry) => entry.isFile()).map((entry) => entry.name);
  for (const file of supersededFiles(present, pinned)) {
    logger.info(`removing ${file}, which is not a pinned artifact anymore`);
    rmSync(join(ARTIFACT_DIR, file), { force: true });
  }
}

export interface ArtifactStatus {
  file: string;
  version: string;
  cached: boolean;
}

export async function artifactStatuses(): Promise<ArtifactStatus[]> {
  return Promise.all(
    knownArtifacts().map(async (pin) => ({ file: pin.file, version: pin.version, cached: await matchesPin(artifactPath(pin), pin) })),
  );
}
