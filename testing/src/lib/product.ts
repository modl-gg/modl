import { existsSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import type { ModLoaderId } from "./server/mod-targets";
import { DIST_DIR, LITEBANS_FIXTURE_JAR, LITEBANS_FIXTURE_SOURCES, ROOT_GRADLE_PROPERTIES, VERSION_CATALOG } from "./paths";
import { settings } from "./settings";
import { escapeRegExp, newestModification } from "./util";

const LITEBANS_FIXTURE_BUILD_HINT = "run npm run fixture:litebans in testing/";

export function gradleProperty(name: string): string {
  if (!existsSync(ROOT_GRADLE_PROPERTIES)) throw new Error(`${ROOT_GRADLE_PROPERTIES} is missing; run the harness from a modl checkout`);
  const match = new RegExp(`^${escapeRegExp(name)}\\s*=\\s*(\\S+)`, "m").exec(readFileSync(ROOT_GRADLE_PROPERTIES, "utf8"));
  if (!match?.[1]) throw new Error(`${name} is missing from ${ROOT_GRADLE_PROPERTIES}`);
  return match[1];
}

export function productVersion(): string {
  return gradleProperty("modl.version");
}

export function serverJavaVersion(): number {
  return Number(gradleProperty("modl.serverJava"));
}

export function catalogVersion(name: string): string {
  const match = new RegExp(`^${escapeRegExp(name)}\\s*=\\s*"([^"]+)"`, "m").exec(readFileSync(VERSION_CATALOG, "utf8"));
  if (!match?.[1]) throw new Error(`${name} is missing from ${VERSION_CATALOG}`);
  return match[1];
}

export function modJarPath(loader: ModLoaderId): string {
  return join(DIST_DIR, `modl-${loader}-${productVersion()}.jar`);
}

export function requireModJar(loader: ModLoaderId): string {
  return requireFile(modJarPath(loader), `modl ${loader} mod jar`);
}

export function pluginJarPath(): string {
  return settings().pluginJarOverride ?? join(DIST_DIR, `modl-${productVersion()}.jar`);
}

export function serverJarPath(): string {
  return settings().serverJarOverride ?? join(DIST_DIR, `modl-server-${productVersion()}.jar`);
}

export function embeddedArchiveName(version: string): string {
  return `modl-embedded-${version}.zip`;
}

export function embeddedArchivePath(): string {
  return settings().embeddedArchiveOverride ?? join(DIST_DIR, embeddedArchiveName(productVersion()));
}

function requireFile(path: string, description: string, buildHint = "run ./gradlew dist in the repository"): string {
  if (!existsSync(path)) {
    throw new Error(`${description} not found at ${path}; ${buildHint} first.`);
  }
  return path;
}

export function requirePluginJar(): string {
  return requireFile(pluginJarPath(), "modl plugin jar");
}

export function requireServerJar(): string {
  return requireFile(serverJarPath(), "modl server jar");
}

export function requireEmbeddedArchive(): string {
  return requireFile(embeddedArchivePath(), "modl embedded server archive");
}

export function requireLiteBansFixtureJar(): string {
  const jar = requireFile(LITEBANS_FIXTURE_JAR, "LiteBans fixture jar", LITEBANS_FIXTURE_BUILD_HINT);
  const builtAt = statSync(jar).mtimeMs;
  const changed = LITEBANS_FIXTURE_SOURCES.filter((source) => newestModification(source) > builtAt);
  if (changed.length > 0) throw new Error(`${jar} is older than ${changed.join(", ")}; ${LITEBANS_FIXTURE_BUILD_HINT} first.`);
  return jar;
}
