import { join } from "node:path";
import { ARTIFACTS, artifactPath, type ArtifactId } from "../artifacts";
import type { PluginChannelLink } from "../bot/bot";
import { writeProperties } from "../server/config-files";
import { lineOf } from "../server/lines";
import type { Logger } from "../log";
import type { GameServerBuild } from "../server/paper";
import type { TopologyName, UpOptions, VoiceHost, VoicePlugin } from "../environment/state";
import { nameUuid, writeText } from "../util";
import type { VoiceClient } from "./client";
import { PlasmoClient } from "./plasmo-client";
import { SvcClient } from "./svc-client";

export type VoicePlatform = "bukkit" | "fabric" | "neoforge" | "forge";
export type VoiceProxy = "velocity" | "bungeecord";

export const VOICE_PLUGIN_NAMES: Record<VoicePlugin, string> = { svc: "Simple Voice Chat", plasmo: "Plasmo Voice" };

interface ServerBuilds {
  bukkit: { artifact: ArtifactId; minimumMinecraft: string };
  mods: Partial<Record<Exclude<VoicePlatform, "bukkit">, Readonly<Record<string, ArtifactId>>>>;
  proxies: Partial<Record<VoiceProxy, ArtifactId>>;
}

const VOICE_BUILDS: Record<VoicePlugin, ServerBuilds> = {
  svc: {
    bukkit: { artifact: "svcBukkit", minimumMinecraft: "1.8.8" },
    mods: { fabric: { "26.4": "svcFabric264" }, neoforge: { "26.4": "svcNeoforge264" }, forge: { "1.20.1": "svcForge1201" } },
    proxies: { velocity: "svcVelocity", bungeecord: "svcBungeecord" },
  },
  plasmo: {
    bukkit: { artifact: "plasmoPaper", minimumMinecraft: "1.21" },
    mods: { fabric: { "26.4": "plasmoFabric264" }, neoforge: { "26.4": "plasmoNeoforge264" }, forge: { "1.20.1": "plasmoForge1201" } },
    proxies: { velocity: "plasmoVelocity", bungeecord: "plasmoBungeecord" },
  },
};

const CONFIG_FOLDERS: Record<VoicePlugin, { bukkit: string; mods: string; proxies: Record<VoiceProxy, string> }> = {
  svc: {
    bukkit: join("plugins", "voicechat"),
    mods: join("config", "voicechat"),
    proxies: { velocity: join("plugins", "voicechat"), bungeecord: join("plugins", "voicechat") },
  },
  plasmo: {
    bukkit: join("plugins", "PlasmoVoice"),
    mods: join("config", "plasmovoice", "server"),
    proxies: { velocity: join("plugins", "plasmovoice"), bungeecord: join("plugins", "PlasmoVoice") },
  },
};

export const PLASMO_FORWARDING_SECRET_VARIABLE = "PLASMO_VOICE_FORWARDING_SECRET";

function versionParts(version: string): number[] {
  return version.split(/[.-]/).map((part) => Number.parseInt(part, 10)).filter((part) => !Number.isNaN(part));
}

export function versionAtLeast(version: string, minimum: string): boolean {
  const left = versionParts(version);
  const right = versionParts(minimum);
  for (let index = 0; index < Math.max(left.length, right.length); index += 1) {
    const difference = (left[index] ?? 0) - (right[index] ?? 0);
    if (difference !== 0) return difference > 0;
  }
  return true;
}

type Resolved = { artifact: ArtifactId } | { unavailable: string };

export function voiceServerBuild(plugin: VoicePlugin, build: GameServerBuild): Resolved {
  const builds = VOICE_BUILDS[plugin];
  const name = VOICE_PLUGIN_NAMES[plugin];
  if (build.voicePlatform === "bukkit") {
    if (versionAtLeast(build.minecraftVersion, builds.bukkit.minimumMinecraft)) return { artifact: builds.bukkit.artifact };
    return { unavailable: `the pinned ${name} build needs Minecraft ${builds.bukkit.minimumMinecraft} or newer, not ${build.minecraftVersion}` };
  }
  const artifact = builds.mods[build.voicePlatform]?.[build.minecraftVersion];
  if (artifact !== undefined) return { artifact };
  return { unavailable: `no ${name} build is pinned for ${build.software} ${build.minecraftVersion} (testing/src/lib/voice/hosts.ts)` };
}

export function topologyProxy(topology: TopologyName): VoiceProxy | null {
  switch (topology) {
    case "network":
      return "velocity";
    case "network-bungee":
      return "bungeecord";
    case "standalone":
    case "remote":
      return null;
  }
}

export function voiceProxyBuild(plugin: VoicePlugin, proxy: VoiceProxy): Resolved {
  const artifact = VOICE_BUILDS[plugin].proxies[proxy];
  return artifact === undefined ? { unavailable: `no ${VOICE_PLUGIN_NAMES[plugin]} proxy build is pinned for ${proxy}` } : { artifact };
}

export function voiceHostUnavailable(options: UpOptions): string | null {
  if (options.voice === "none") return null;
  const server = voiceServerBuild(options.voice, lineOf(options).paper);
  if ("unavailable" in server) return server.unavailable;
  const proxy = topologyProxy(options.topology);
  if (proxy === null) return null;
  const relay = voiceProxyBuild(options.voice, proxy);
  return "unavailable" in relay ? relay.unavailable : null;
}

const BUKKIT_RELOAD_REFUSALS: Record<VoicePlugin, string | null> = {
  svc: null,
  plasmo:
    "Plasmo Voice for Paper registers its commands through Paper's lifecycle API, so Paper refuses /reload (A lifecycle event handler has been registered which makes reloading plugins not possible)",
};

export function voiceReloadRefusal(options: Pick<UpOptions, "line" | "voice">): string | null {
  if (options.voice === "none" || lineOf(options).paper.voicePlatform !== "bukkit") return null;
  return BUKKIT_RELOAD_REFUSALS[options.voice];
}

function resolved(result: Resolved): ArtifactId {
  if ("unavailable" in result) throw new Error(result.unavailable);
  return result.artifact;
}

export function voiceServerArtifacts(options: UpOptions): ArtifactId[] {
  return options.voice === "none" ? [] : [resolved(voiceServerBuild(options.voice, lineOf(options).paper))];
}

export function voiceProxyArtifacts(options: UpOptions): ArtifactId[] {
  const proxy = topologyProxy(options.topology);
  return options.voice === "none" || proxy === null ? [] : [resolved(voiceProxyBuild(options.voice, proxy))];
}

function svcProperties(port: number): Record<string, string> {
  return { port: String(port), bind_address: "" };
}

function plasmoHost(port: number): string {
  return ["[host]", 'ip = "0.0.0.0"', `port = ${String(port)}`, ""].join("\n");
}

function writeVoiceConfig(plugin: VoicePlugin, folder: string, port: number, proxy: boolean): void {
  if (plugin === "svc") writeProperties(join(folder, proxy ? "voicechat-proxy.properties" : "voicechat-server.properties"), svcProperties(port));
  else writeText(join(folder, "config.toml"), plasmoHost(port));
}

export function voiceServerJars(options: UpOptions): string[] {
  return voiceServerArtifacts(options).map(artifactPath);
}

export function voiceProxyJars(options: UpOptions): string[] {
  return voiceProxyArtifacts(options).map(artifactPath);
}

export function writeVoiceServerConfig(dir: string, options: UpOptions, port: number): void {
  const plugin = options.voice;
  if (plugin === "none") return;
  const bukkit = lineOf(options).paper.voicePlatform === "bukkit";
  writeVoiceConfig(plugin, join(dir, bukkit ? CONFIG_FOLDERS[plugin].bukkit : CONFIG_FOLDERS[plugin].mods), port, false);
}

export function writeVoiceProxyConfig(dir: string, options: UpOptions, port: number): void {
  const plugin = options.voice;
  const proxy = topologyProxy(options.topology);
  if (plugin === "none" || proxy === null) return;
  writeVoiceConfig(plugin, join(dir, CONFIG_FOLDERS[plugin].proxies[proxy]), port, true);
}

export function voiceEnvironment(options: UpOptions, proxyForwardingSecret: string): Record<string, string> {
  if (options.voice !== "plasmo" || topologyProxy(options.topology) === null) return {};
  return { [PLASMO_FORWARDING_SECRET_VARIABLE]: nameUuid(`plasmo-voice:${proxyForwardingSecret}`) };
}

export function voicePluginVersion(options: UpOptions): string | null {
  const [artifact] = voiceServerArtifacts(options);
  return artifact === undefined ? null : ARTIFACTS[artifact].version;
}

export function voiceClientFor(options: UpOptions, link: PluginChannelLink, logger: Logger): VoiceClient {
  const version = voicePluginVersion(options);
  const plugin: VoiceHost = options.voice;
  if (version === null) throw new Error("this environment runs no voice plugin; start it with --voice svc or --voice plasmo");
  switch (plugin) {
    case "svc":
      return new SvcClient(link, logger);
    case "plasmo":
      return new PlasmoClient(link, version, logger);
    case "none":
      throw new Error("this environment runs no voice plugin; start it with --voice svc or --voice plasmo");
  }
}

export const SVC_NATIVE_MUTE_VERSION = "2.7";

export function nativeVoiceMuteUnsupported(options: UpOptions): string | null {
  return nativeMuteMissing(options.voice, voicePluginVersion(options));
}

export function nativeMuteMissing(voice: VoiceHost, version: string | null): string | null {
  if (voice !== "svc" || version === null) return "native voice mutes are a Simple Voice Chat feature";
  if (versionAtLeast(version, SVC_NATIVE_MUTE_VERSION)) return null;
  return `the pinned Simple Voice Chat ${version} has no native mute (setForceMuted arrives in ${SVC_NATIVE_MUTE_VERSION}); modl cancels the microphone packets instead, which voice-mute covers`;
}
