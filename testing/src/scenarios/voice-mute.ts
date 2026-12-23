import { basename, join } from "node:path";
import type { TestBot } from "../lib/bots/bot";
import { ConsoleCommands, ConsolePatterns, Endpoints, PARDON_SUCCESS, PlayerCommands, PlayerNotices, ViaVersionProblems, VoicePluginProblems, VoiceScopes, punishmentIssued } from "../lib/contract";
import { HttpStatus, jsonArray, jsonField, jsonString } from "../lib/http";
import type { LogMark } from "../lib/logs";
import { replaceSharedFile } from "../lib/shared-files";
import type { TopologyName } from "../lib/state";
import type { VoiceClient } from "../lib/voice/client";
import { nativeVoiceMuteUnsupported } from "../lib/voice/hosts";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import { reloadUnsupported } from "./support";

const VOICE_TOPOLOGIES: readonly TopologyName[] = ["standalone", "network", "network-bungee", "remote"];
const CHAT_AND_VOICE_TYPE = "HarnessVoiceMute";
const VOICE_ONLY_TYPE = "HarnessVoiceOnly";
const CHAT_ONLY_TYPE = "HarnessChatOnly";
const PROBE_FRAMES = 25;
const HEAR_WINDOW_MS = 4000;
const SETTLE_MS = 20_000;
const TYPE_PICKUP_MS = 60_000;
const NOTICE_TIMEOUT_MS = 8000;
const TEMP_MUTE_SECONDS = 20;
const EXPIRY_MARGIN_MS = 25_000;
const REJOIN_TIMEOUT_MS = 30_000;
const SILENT_PROBES = 3;
const NETWORK_MEMBER = "survival";
const PROXY_STATUS_TIMEOUT_MS = 60_000;

interface Pair {
  speakerBot: TestBot;
  listenerBot: TestBot;
  speaker: VoiceClient;
  listener: VoiceClient;
}

async function hearsOnce(t: ScenarioContext, pair: Pair): Promise<boolean> {
  const since = Date.now();
  await pair.speaker.speak("probe", PROBE_FRAMES);
  const deadline = Date.now() + HEAR_WINDOW_MS;
  while (Date.now() < deadline) {
    if (pair.listener.heardFrom(pair.speaker.uuid, since).length > 0) return true;
    await t.sleep(100);
  }
  return false;
}

async function settlesTo(t: ScenarioContext, pair: Pair, heard: boolean): Promise<boolean> {
  const deadline = Date.now() + SETTLE_MS;
  while (Date.now() < deadline) {
    if ((await hearsOnce(t, pair)) === heard) return true;
  }
  return false;
}

async function chatReaches(t: ScenarioContext, pair: Pair): Promise<boolean> {
  const marker = `voice-${Date.now().toString(36)}`;
  const since = pair.listenerBot.lastSeq;
  pair.speakerBot.chat(marker);
  await t.sleep(3000);
  return pair.listenerBot.messagesSince(since).some((message) => message.text.includes(marker));
}

async function chatSettlesTo(t: ScenarioContext, pair: Pair, open: boolean): Promise<boolean> {
  const deadline = Date.now() + SETTLE_MS;
  while (Date.now() < deadline) {
    if ((await chatReaches(t, pair)) === open) return true;
  }
  return false;
}

async function joinPair(t: ScenarioContext, tag: string): Promise<Pair> {
  const speakerBot = await t.step(`a ${tag} speaker joins`, async () => t.bot(t.playerName(`${tag}S`)));
  const listenerBot = await t.step(`a ${tag} listener joins`, async () => t.bot(t.playerName(`${tag}L`)));
  return t.step("both connect to voice chat", async () => {
    const speaker = await t.voice(speakerBot);
    const listener = await t.voice(listenerBot);
    return { speakerBot, listenerBot, speaker, listener };
  });
}

async function voiceReaches(t: ScenarioContext, pair: Pair, label: string): Promise<void> {
  await t.step(label, async () => {
    t.check("the listener hears the speaker", await settlesTo(t, pair, true));
  });
}

async function punish(t: ScenarioContext, target: string, type: string): Promise<void> {
  const deadline = Date.now() + TYPE_PICKUP_MS;
  while (Date.now() < deadline) {
    const result = await t.consoleRun(ConsoleCommands.punish(target, type, `harness ${type}`), {
      expect: punishmentIssued(type, target),
      timeoutMs: 10_000,
    });
    if (result.matched !== null) return;
    await t.sleep(3000);
  }
  throw new Error(`the console never issued ${type} for ${target}`);
}

async function unmute(t: ScenarioContext, pair: Pair): Promise<void> {
  await t.consoleExpect(ConsoleCommands.unmute(pair.speakerBot.username), PARDON_SUCCESS);
}

async function moveBoth(pair: Pair, server: string): Promise<void> {
  const since = Date.now();
  for (const bot of [pair.speakerBot, pair.listenerBot]) {
    const switches = bot.serverSwitches;
    bot.chat(PlayerCommands.switchServer(server));
    await bot.awaitServerSwitch(switches);
  }
  await pair.speaker.rejoin(since, REJOIN_TIMEOUT_MS);
  await pair.listener.rejoin(since, REJOIN_TIMEOUT_MS);
}

function isNetwork(t: ScenarioContext): boolean {
  return t.env.state.topology === "network" || t.env.state.topology === "network-bungee";
}

async function proxyFeatures(t: ScenarioContext): Promise<unknown> {
  const deadline = Date.now() + PROXY_STATUS_TIMEOUT_MS;
  let features: unknown = null;
  while (Date.now() < deadline) {
    const result = await t.instance.apiWithCredentials(Endpoints.connectedServers);
    t.require(result.status === HttpStatus.ok, `the connected servers list answered ${String(result.status)}`);
    const proxy = jsonArray(result.json, "servers").find((server) => jsonString(server, "role") === "SERVER_ROLE_CORE");
    features = jsonField(proxy, "features") ?? null;
    if (jsonField(jsonField(features, "voice"), "voiceMutesActive") === true) return features;
    await t.sleep(1000);
  }
  return features;
}

export const voiceMute = defineScenario({
  name: "voice-mute",
  description:
    "a chat and voice mute silences the player in voice chat and tells them on the action bar, unmute restores voice, voice-only and chat-only types close only their own channel, a chat-only type changed to voice only applies to a muted player at once, and on networks the mute follows the player to another member",
  topologies: VOICE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  async run(t: ScenarioContext) {
    const pair = await joinPair(t, "Vm");
    const target = pair.speakerBot.username;
    const types = await t.step("the harness mute types exist", async () => ({
      both: await t.instance.ensureMuteType(CHAT_AND_VOICE_TYPE, VoiceScopes.chatAndVoice),
      voice: await t.instance.ensureMuteType(VOICE_ONLY_TYPE, VoiceScopes.voice),
      chat: await t.instance.ensureMuteType(CHAT_ONLY_TYPE, VoiceScopes.chat),
    }));
    if (isNetwork(t) && t.env.state.options.voice === "plasmo") {
      await t.step("the proxy's Plasmo Voice integration enforces mutes and reports no replay or anticheat facts", async () => {
        const features = await proxyFeatures(t);
        t.check("the proxy reports voice mutes active", jsonField(jsonField(features, "voice"), "voiceMutesActive") === true, features);
        t.check("the proxy reports no replay or anticheat facts", jsonField(features, "serverFeaturesAbsent") === true, features);
      });
    }
    await voiceReaches(t, pair, "voice reaches the listener before any mute");

    await t.step("a chat and voice mute silences the speaker and shows the muted notice on the action bar", async () => {
      const since = pair.speakerBot.lastSeq;
      await punish(t, target, CHAT_AND_VOICE_TYPE);
      t.check("the listener no longer hears the speaker", await settlesTo(t, pair, false));
      const notice = await pair.speakerBot.awaitActionBar(PlayerNotices.voiceMuted, NOTICE_TIMEOUT_MS, since);
      t.evidence("muted notice", notice.text);
      t.check("the speaker's chat is blocked too", await chatSettlesTo(t, pair, false));
    });

    await t.step("unmute restores voice and chat", async () => {
      await unmute(t, pair);
      t.check("the listener hears the speaker again", await settlesTo(t, pair, true));
      t.check("the speaker's chat reaches the listener again", await chatSettlesTo(t, pair, true));
    });

    await t.step("a voice-only mute closes voice and leaves chat open", async () => {
      await punish(t, target, VOICE_ONLY_TYPE);
      t.check("the listener no longer hears the speaker", await settlesTo(t, pair, false));
      t.check("the speaker's chat still reaches the listener", await chatReaches(t, pair));
      await unmute(t, pair);
      t.check("voice returns after the unmute", await settlesTo(t, pair, true));
    });

    await t.step("a chat-only mute blocks chat and leaves voice open", async () => {
      await punish(t, target, CHAT_ONLY_TYPE);
      t.check("the speaker's chat is blocked", await chatSettlesTo(t, pair, false));
      t.check("the listener still hears the speaker", await hearsOnce(t, pair));
    });

    await t.step("changing the chat-only type to voice only silences the muted speaker and reopens chat without a reconnect", async () => {
      await t.instance.setMuteTypeScope(types.chat, CHAT_ONLY_TYPE, VoiceScopes.voice);
      t.check("the listener no longer hears the speaker", await settlesTo(t, pair, false));
      t.check("the speaker's chat reaches the listener again", await chatSettlesTo(t, pair, true));
      await t.instance.setMuteTypeScope(types.chat, CHAT_ONLY_TYPE, VoiceScopes.chat);
      t.check("changing it back reopens voice", await settlesTo(t, pair, true));
      t.check("changing it back blocks chat again", await chatSettlesTo(t, pair, false));
      await unmute(t, pair);
    });

    if (!isNetwork(t)) return;

    await t.step(`a muted speaker stays muted after moving to ${NETWORK_MEMBER}`, async () => {
      await punish(t, target, CHAT_AND_VOICE_TYPE);
      t.check("the listener no longer hears the speaker", await settlesTo(t, pair, false));
      await moveBoth(pair, NETWORK_MEMBER);
      t.check(`the speaker stays silent on ${NETWORK_MEMBER}`, await settlesTo(t, pair, false));
      await unmute(t, pair);
      t.check(`the listener hears the speaker on ${NETWORK_MEMBER} after the unmute`, await settlesTo(t, pair, true));
    }, { timeoutMs: 240_000 });
  },
});

export const voiceMuteExpiry = defineScenario({
  name: "voice-mute-expiry",
  description: "a temporary mute silences the player in voice chat and voice returns on its own when the mute runs out",
  topologies: VOICE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  async run(t: ScenarioContext) {
    const pair = await joinPair(t, "Ve");
    await voiceReaches(t, pair, "voice reaches the listener before the mute");

    const expiresAt = await t.step(`a ${String(TEMP_MUTE_SECONDS)} second mute silences the speaker`, async () => {
      const issuedAt = Date.now();
      const duration = `${String(TEMP_MUTE_SECONDS)}s`;
      await t.consoleExpect(ConsoleCommands.tempMute(pair.speakerBot.username, duration, "harness voice expiry"), punishmentIssued("mute", pair.speakerBot.username));
      t.check("the listener no longer hears the speaker", await settlesTo(t, pair, false));
      return issuedAt + TEMP_MUTE_SECONDS * 1000;
    });

    await t.step("voice returns once the mute runs out, without an unmute", async () => {
      const wait = expiresAt - Date.now();
      if (wait > 0) await t.sleep(wait);
      const deadline = Date.now() + EXPIRY_MARGIN_MS;
      let heard = false;
      while (!heard && Date.now() < deadline) heard = await hearsOnce(t, pair);
      t.check(`the listener hears the speaker within ${String(EXPIRY_MARGIN_MS / 1000)} seconds of the expiry`, heard);
    }, { timeoutMs: 120_000 });
  },
});

export const voiceMuteNative = defineScenario({
  name: "voice-mute-native",
  description: "on Simple Voice Chat 2.7 or newer a voice mute uses the native forced mute, so the speaker stays silent and unmute lifts it",
  topologies: VOICE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc"],
  unsupportedBy: nativeVoiceMuteUnsupported,
  async run(t: ScenarioContext) {
    const pair = await joinPair(t, "Vn");
    await t.step("the integration reports native mutes", async () => {
      const attached = await t.env.log(t.coreServer).find(ConsolePatterns.voiceIntegrationAttached);
      t.check("the integration attached for mutes", attached.some((line) => line.text.includes("mutes")), attached.map((line) => line.text));
    });
    await voiceReaches(t, pair, "voice reaches the listener before the mute");
    await t.step("a chat and voice mute silences the speaker through the native mute", async () => {
      await t.instance.ensureMuteType(CHAT_AND_VOICE_TYPE, VoiceScopes.chatAndVoice);
      await punish(t, pair.speakerBot.username, CHAT_AND_VOICE_TYPE);
      t.check("the listener no longer hears the speaker", await settlesTo(t, pair, false));
    });
    await t.step("unmute lifts the native mute", async () => {
      await unmute(t, pair);
      t.check("the listener hears the speaker again", await settlesTo(t, pair, true));
    });
  },
});

async function staysSilent(t: ScenarioContext, pair: Pair): Promise<boolean> {
  for (let probe = 0; probe < SILENT_PROBES; probe++) {
    if (await hearsOnce(t, pair)) return false;
  }
  return true;
}

async function viaDropSince(t: ScenarioContext, pair: Pair, since: LogMark): Promise<string | null> {
  for (const bot of [pair.speakerBot, pair.listenerBot]) {
    if (bot.connected) continue;
    const drop = (await t.env.log(t.coreServer).find(ViaVersionProblems.droppedAfterReload(bot.username), since)).at(0);
    if (drop !== undefined) return drop.text;
  }
  return null;
}

async function inconclusiveAfterViaDrop(t: ScenarioContext, pair: Pair, since: LogMark): Promise<boolean> {
  const drop = await viaDropSince(t, pair, since);
  if (drop === null) return false;
  t.inconclusive(`the server dropped a bot after the reload because the reloaded ViaVersion could not load its classes any more, so voice could not be measured: ${drop}`);
  return true;
}

async function measuredAfterReload(t: ScenarioContext, pair: Pair, since: LogMark, name: string, condition: boolean): Promise<boolean> {
  if (await inconclusiveAfterViaDrop(t, pair, since)) return false;
  for (const bot of [pair.speakerBot, pair.listenerBot]) t.check(`${bot.username} is still connected`, bot.connected);
  t.check(name, condition);
  return true;
}

async function reloadAndRejoin(t: ScenarioContext, pair: Pair, label: string, replaceJar: () => Promise<void>, firstReloadAt: LogMark): Promise<void> {
  await t.step(`${label} restarts modl and reattaches the voice integration`, async () => {
    const log = t.env.log(t.coreServer);
    const since = await log.mark();
    const reloadedAt = Date.now();
    await replaceJar();
    await t.sendReload(t.coreServer);
    await log.waitFor(ConsolePatterns.bukkitReloadComplete, { since, timeoutMs: 120_000, requireRunning: true });
    await log.waitFor(ConsolePatterns.pluginBooted, { since, timeoutMs: 240_000, requireRunning: true, failOn: ConsolePatterns.pluginFailed });
    await log.waitFor(ConsolePatterns.voiceIntegrationAttached, { since, timeoutMs: 60_000, requireRunning: true, failOn: ConsolePatterns.voiceIntegrationFailed });
    try {
      await pair.speaker.rejoin(reloadedAt, REJOIN_TIMEOUT_MS);
      await pair.listener.rejoin(reloadedAt, REJOIN_TIMEOUT_MS);
    } catch (error) {
      if (await inconclusiveAfterViaDrop(t, pair, firstReloadAt)) return;
      throw error;
    }
  }, { timeoutMs: 420_000, ignoreProblems: [VoicePluginProblems.svcReloadWarning] });
}

export const voiceMuteReload = defineScenario({
  name: "voice-mute-reload",
  description:
    "a voice mute first enforced after /reload confirm with a replaced modl jar silences the speaker, a mute in force before a second replaced-jar /reload still silences the speaker afterwards without a new mute, and new mutes still apply after it",
  topologies: ["standalone"],
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  unsupportedBy: reloadUnsupported,
  async run(t: ScenarioContext) {
    const pair = await joinPair(t, "Vr");
    const target = pair.speakerBot.username;
    const pluginJar = join(t.env.server(t.coreServer).dataDir, "plugins", basename(t.env.state.pluginJar));
    const replaceJar = async (): Promise<void> => {
      await replaceSharedFile(t.env.state.pluginJar, pluginJar);
    };
    await t.step("the chat and voice mute type exists", async () => t.instance.ensureMuteType(CHAT_AND_VOICE_TYPE, VoiceScopes.chatAndVoice));
    await voiceReaches(t, pair, "voice reaches the listener before the reloads");

    const firstReloadAt = await t.env.log(t.coreServer).mark();
    await reloadAndRejoin(t, pair, "/reload with a replaced modl jar before any mute", replaceJar, firstReloadAt);
    const measured = async (name: string, condition: boolean): Promise<boolean> => measuredAfterReload(t, pair, firstReloadAt, name, condition);
    await t.step("the first muted speech after the replaced-jar /reload is silenced", async () => {
      if (!(await measured("the listener hears the speaker after the reload", await settlesTo(t, pair, true)))) return;
      await punish(t, target, CHAT_AND_VOICE_TYPE);
      await measured("the muted speaker is silent", await settlesTo(t, pair, false));
    });

    await reloadAndRejoin(t, pair, "a second /reload with a replaced modl jar", replaceJar, firstReloadAt);
    await t.step("the mute from before the second reload still silences the speaker without being issued again", async () => {
      if (!(await measured("the muted speaker is silent", await settlesTo(t, pair, false)))) return;
      if (!(await measured("the muted speaker stays silent", await staysSilent(t, pair)))) return;
      await unmute(t, pair);
      await measured("the listener hears the speaker after the unmute", await settlesTo(t, pair, true));
    });

    await t.step("after the second /reload a new voice mute silences the speaker and unmute restores it", async () => {
      await punish(t, target, CHAT_AND_VOICE_TYPE);
      if (!(await measured("the muted speaker is silent", await settlesTo(t, pair, false)))) return;
      await unmute(t, pair);
      await measured("the listener hears the speaker after the unmute", await settlesTo(t, pair, true));
    });
  },
});
