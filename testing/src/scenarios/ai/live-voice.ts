import { LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT } from "../../lib/voice/acknowledgements";
import { CHAT_ABUSE } from "../../lib/ai/ai-moderation-settings";
import { AiStub, PROBE_TRANSCRIPTION_MODEL, TRANSCRIPTION_STUB_PROVIDER, type StubRequest } from "../../lib/ai/ai-stub";
import { Endpoints, VoiceReportEndpoints } from "../../lib/contract/contract";
import { apiErrorCode, HttpStatus, jsonArray, jsonField, jsonObject, jsonString } from "../../lib/panel/http";
import {
  AutomodDecisions,
  LiveEndpoints,
  LiveErrors,
  LiveOutcomeModes,
  LiveRuleActions,
  LiveVoiceModes,
  LiveVoiceScopes,
  VoiceLogKinds,
} from "../../lib/ai/live-contract";
import { encodeVoiceSegment } from "../../lib/panel/minecraft-api";
import { errorMessage } from "../../lib/util";
import type { VoiceClient } from "../../lib/voice/client";
import { segmentDueMs, WATCH_LIST_REFRESH_MS } from "../../lib/voice/recorder-limits";
import { oggSample } from "../../lib/voice/samples";
import { largestSegmentBytes, smallestSegmentBytes } from "../../lib/voice/segment-audio";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import {
  automodTicketNow,
  awaitEpisodes,
  connectStub,
  findAutomodTicket,
  LIVE_MODEL,
  liveSettings,
  type OriginalLive,
  readOriginal,
  ROOMY_ESCALATION,
  setPolicy,
  stopStub,
  termList,
  versionOf,
} from "./live-moderation-support";
import { expectOk, send } from "../session-support";
import { clipTracks, joinSpeaker, playServer, voiceFeatureReaches, VOICE_EVIDENCE_TOPOLOGIES, type Speaker } from "../voice/voice-evidence-support";

const SPOKEN_WORD = "banana";
const UNSPOKEN_WORD = "harnessquietterm";
const VOICE_FOLDER = "voice";
const CASE_TIMEOUT_MS = 240_000;
const SPEECH_TIMEOUT_MS = 120_000;
const TRANSCRIPTION_MS = 60_000;
const SEGMENT_DELIVERY_MS = 5000;
const WATCH_LIST_MS = 3 * WATCH_LIST_REFRESH_MS;
const WATCH_LIST_DELIVERY_MS = 2000;
const UNREADABLE_AUDIO = Uint8Array.of(0);
const SPEAK_AGAIN_MS = 50_000;
const MICROPHONE_REPORT_MS = 180_000;
const UNWATCHED_ROUNDS = 3;
const POLL_MS = 1000;
const NO_TICKET_MS = 12_000;

const WATCH_LIST_VOICE = {
  scope: LiveVoiceScopes.watched,
  watched: { staffList: true, liveTextFlags: false, repeatedReports: false, recentMutes: false, newAccounts: false },
};

async function saveVoice(t: ScenarioContext, voiceMode: string, voice: object = WATCH_LIST_VOICE): Promise<void> {
  const settings = await liveSettings(t);
  await expectOk(t, "PUT", LiveEndpoints.dataFlow, {
    expectedVersion: versionOf(settings),
    voiceMode,
    voice,
    acknowledgements: voiceMode === LiveVoiceModes.off ? [] : [LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT],
  });
}

async function setTerm(t: ScenarioContext, term: string): Promise<void> {
  await setPolicy(t, { rules: { termLists: [termList("harness-voice", LiveRuleActions.flag, term)], allowTerms: [], regexRules: [] } });
}

async function connectTranscription(t: ScenarioContext, stub: AiStub): Promise<void> {
  await expectOk(t, "PUT", VoiceReportEndpoints.transcriptionConnection(TRANSCRIPTION_STUB_PROVIDER), stub.connection({ model: PROBE_TRANSCRIPTION_MODEL }));
}

async function restoreVoice(t: ScenarioContext, original: OriginalLive, transcriptionProvider: string): Promise<void> {
  try {
    await t.step("the voice settings are restored", async () => {
      await saveVoice(t, jsonString(original.data, "voiceMode") ?? LiveVoiceModes.off, jsonObject(original.data, "voice") ?? WATCH_LIST_VOICE);
      await send(t, "DELETE", VoiceReportEndpoints.transcriptionConnection(TRANSCRIPTION_STUB_PROVIDER));
      await expectOk(t, "PUT", VoiceReportEndpoints.transcriptionSettings, { activeProvider: transcriptionProvider });
    }, { allowConsoleErrors: true });
  } finally {
    await stopStub(t, original);
  }
}

interface SegmentAnswer {
  status: number;
  code: string | null;
  body: string;
}

async function sendSegment(t: ScenarioContext, speaker: Speaker, audio: Uint8Array = oggSample("probe")): Promise<SegmentAnswer> {
  const result = await t.instance.apiWithCredentials(Endpoints.minecraftVoiceSegments, {
    method: "POST",
    auth: "api-key",
    protobuf: encodeVoiceSegment(speaker.voice.uuid, playServer(t), audio),
  });
  return { status: result.status, code: apiErrorCode(result), body: result.text.slice(0, 400) };
}

async function awaitWatched(t: ScenarioContext, speaker: Speaker): Promise<void> {
  const deadline = Date.now() + WATCH_LIST_MS;
  for (;;) {
    const answer = await sendSegment(t, speaker, UNREADABLE_AUDIO);
    if (answer.status === HttpStatus.badRequest && answer.code === LiveErrors.segmentInvalid) return;
    t.require(answer.status === HttpStatus.forbidden && answer.code === LiveErrors.speakerRefused,
      `an unreadable segment of ${speaker.bot.username} answered ${String(answer.status)}: ${answer.body}`);
    t.require(Date.now() < deadline, `the backend still refused to hear ${speaker.bot.username} ${String(WATCH_LIST_MS / 1000)} seconds after staff started watching`);
    await t.sleep(POLL_MS);
  }
}

async function voiceLogs(t: ScenarioContext, speaker: Speaker): Promise<unknown[]> {
  return jsonArray((await expectOk(t, "GET", Endpoints.playerVoiceLogs(speaker.voice.uuid))).json, "entries");
}

interface OpenMicrophone {
  close(): Promise<string | null>;
}

function openMicrophone(voice: VoiceClient): OpenMicrophone {
  const closed = new AbortController();
  const stayNoisy = async (): Promise<void> => {
    while (!closed.signal.aborted) await voice.speak("pink-noise", undefined, closed.signal);
  };
  const ended = stayNoisy().then(() => null, errorMessage);
  return {
    close: async () => {
      closed.abort();
      return ended;
    },
  };
}

interface Speech {
  startedAt: number;
  endedAt: number;
  failure: string | null;
}

async function speakRounds(voice: VoiceClient, rounds: number): Promise<Speech> {
  const startedAt = Date.now();
  const speak = async (): Promise<void> => {
    for (let round = 0; round < rounds; round += 1) await voice.speak("probe");
  };
  const failure = await speak().then(() => null, errorMessage);
  return { startedAt, endedAt: Date.now(), failure };
}

async function transcribedSince(stub: AiStub, before: number): Promise<StubRequest[]> {
  return (await stub.transcriptions()).slice(before);
}

function audioEvidence(sent: readonly StubRequest[]): object {
  return {
    transcribedBytes: sent.map((request) => request.audioBytes),
    oneProbeAtMost: largestSegmentBytes("probe"),
    unwatchedSpeechAtLeast: smallestSegmentBytes("probe", UNWATCHED_ROUNDS),
    noiseSegmentAtLeast: smallestSegmentBytes("pink-noise"),
  };
}

async function speakOnceTranscribed(t: ScenarioContext, stub: AiStub, speaker: Speaker, before: number): Promise<void> {
  await speaker.voice.speak("probe");
  const deadline = Date.now() + TRANSCRIPTION_MS;
  while ((await transcribedSince(stub, before)).length === 0) {
    t.require(Date.now() < deadline, `the speech of ${speaker.bot.username} was not transcribed within ${String(TRANSCRIPTION_MS / 1000)} seconds`);
    await t.sleep(POLL_MS);
  }
}

async function leftNoText(t: ScenarioContext, speaker: Speaker): Promise<void> {
  t.check("no automod ticket was opened for speech that breaks no rule", await automodTicketNow(t, speaker.bot.username) === null);
  t.check("no text was logged for speech that breaks no rule", (await voiceLogs(t, speaker)).length === 0);
}

async function ticketForSpeech(t: ScenarioContext, speaker: Speaker): Promise<string> {
  const deadline = Date.now() + SPEECH_TIMEOUT_MS;
  for (;;) {
    const ticketId = await findAutomodTicket(t, speaker.bot.username, SPEAK_AGAIN_MS, POLL_MS);
    if (ticketId !== null) return ticketId;
    t.require(Date.now() < deadline, `no automod ticket was opened for the speech of ${speaker.bot.username} within ${String(SPEECH_TIMEOUT_MS / 1000)} seconds`);
    await speaker.voice.speak("probe");
  }
}

export const liveVoice = defineScenario({
  name: "live-voice",
  description:
    "live voice moderation transcribes only watched players, stores nothing that is not flagged, turns a flagged phrase into a clip on an automod episode without punishing, refuses segments of unwatched players, and counts an open microphone",
  topologies: VOICE_EVIDENCE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  async run(t: ScenarioContext) {
    const original = await t.step("the current live moderation and AI settings are read", async () => readOriginal(t, { ai: true }));
    const transcriptionProvider = await t.step("the active transcription provider is read", async () =>
      jsonString((await expectOk(t, "GET", VoiceReportEndpoints.transcriptionSettings)).json, "activeProvider") ?? "");
    try {
      const stub = await t.step("the AI stub starts and is connected for chat and transcription", async () => {
        const started = await AiStub.start(t.env.state.project);
        await connectStub(t, started);
        await connectTranscription(t, started);
        return started;
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("live voice moderation observes watched players", async () => {
        await setPolicy(t, {
          escalation: ROOMY_ESCALATION,
          outcomes: { rules: [{ outcomeTarget: CHAT_ABUSE, mode: LiveOutcomeModes.flag }], alerts: [], automodTicketsPerDay: 1000, automodWebhook: false },
        });
        await setTerm(t, UNSPOKEN_WORD);
        await saveVoice(t, LiveVoiceModes.observe);
        await voiceFeatureReaches(t, "liveVoiceActive", true);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      const { storedBefore, transcribedBefore } = await t.step("the stored voice files and the transcriptions so far are listed", async () => ({
        storedBefore: await t.env.storedObjects(VOICE_FOLDER),
        transcribedBefore: (await stub.transcriptions()).length,
      }));
      const noisy = await t.step("a player with an open microphone joins voice and is told", async () => joinSpeaker(t, "LvO"));
      const microphone = openMicrophone(noisy.voice);
      const clean = await t.step("a player who breaks no rule joins voice and is told", async () => joinSpeaker(t, "LvC"));
      const watched = await t.step("the player who will be flagged joins voice and is told", async () => joinSpeaker(t, "LvW"));
      await t.step("staff watch two of the players", async () => {
        for (const player of [clean, watched]) await expectOk(t, "POST", LiveEndpoints.watch(player.voice.uuid), { hours: 1, reason: "harness live voice" });
      });
      const unwatched = await t.step("another player joins voice and is told", async () => joinSpeaker(t, "LvU"));

      await t.step("the watch list is in force and nothing was transcribed so far", async () => {
        for (const player of [clean, watched]) await awaitWatched(t, player);
        await t.sleep(WATCH_LIST_DELIVERY_MS);
        const early = await transcribedSince(stub, transcribedBefore);
        t.check("nothing was sent for transcription before a watched player spoke", early.length === 0, audioEvidence(early));
      });

      const unwatchedSpeech = speakRounds(unwatched.voice, UNWATCHED_ROUNDS);
      await t.step("a segment of an unwatched player is refused", async () => {
        const refused = await sendSegment(t, unwatched);
        t.check("the backend answers 403 with its code", refused.status === HttpStatus.forbidden && refused.code === LiveErrors.speakerRefused, refused);
      });

      await t.step("speech of a watched player that breaks no rule is transcribed", async () =>
        speakOnceTranscribed(t, stub, clean, transcribedBefore), { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("the speech of a player nobody watches is never transcribed, and speech that breaks no rule leaves nothing behind", async () => {
        const { startedAt, endedAt, failure } = await unwatchedSpeech;
        t.require(failure === null, `${unwatched.bot.username} could not talk: ${failure ?? ""}`);
        const delivered = startedAt + segmentDueMs(endedAt - startedAt) + SEGMENT_DELIVERY_MS;
        await t.sleep(Math.max(0, delivered - Date.now()));
        await leftNoText(t, clean);
        const sent = await transcribedSince(stub, transcribedBefore);
        t.evidence("transcribed audio", audioEvidence(sent));
        t.check("the one burst of the watched player is the only speech transcribed", sent.length === 1, audioEvidence(sent));
        t.check("no transcribed audio is larger than that burst", sent.every((request) => request.audioBytes <= largestSegmentBytes("probe")), audioEvidence(sent));
        const stored = await t.env.storedObjects(VOICE_FOLDER);
        t.check("no audio was stored", stored.length === storedBefore.length, { storedBefore, stored });
      }, { timeoutMs: CASE_TIMEOUT_MS });

      const episode = await t.step("a flagged phrase opens an automod ticket with an episode", async () => {
        await setTerm(t, SPOKEN_WORD);
        await watched.voice.speak("probe");
        const stored = await t.env.storedObjects(VOICE_FOLDER);
        t.check("the speech that breaks no rule has still stored no audio", stored.length === storedBefore.length, { storedBefore, stored });
        const ticketId = await ticketForSpeech(t, watched);
        const episodes = await awaitEpisodes(t, ticketId, 1, POLL_MS);
        t.evidence("episodes", episodes);
        const first = episodes[0];
        t.require(first !== undefined, "the automod ticket has no episode");
        t.check("the live model was asked", (await stub.requests()).some((request) => request.model === LIVE_MODEL));
        t.check("it suggests Chat Abuse", jsonString(first, "outcomeTarget") === CHAT_ABUSE, first);
        t.check("live voice never punishes", episodes.every((entry) => jsonString(entry, "punishmentId") === null
          && jsonString(entry, "decision") === AutomodDecisions.pending), episodes);
        return first;
      }, { timeoutMs: SPEECH_TIMEOUT_MS + CASE_TIMEOUT_MS });

      await t.step("the episode quotes a saved clip that holds only the flagged player", async () => {
        const quotes = jsonArray(episode, "evidence").map((line) => jsonField(line, "voice")).filter((voice) => voice !== undefined);
        const clipId = jsonString(quotes[0], "clipId");
        t.require(clipId, "the episode quotes no voice clip");
        t.check("the quote names the flagged player", quotes.every((quote) => jsonString(quote, "speakerUuid") === watched.voice.uuid), quotes);
        const tracks = await clipTracks(t, clipId);
        t.check("the clip has one track of the flagged player", tracks.length === 1 && tracks[0]?.speakerUuid === watched.voice.uuid, tracks);
        t.check("the clip is in storage", (await t.env.storedObjects(VOICE_FOLDER)).length > storedBefore.length);
        const logged = await voiceLogs(t, watched);
        t.evidence("voice log", logged);
        t.check("the voice log links the clip", logged.some((entry) => jsonString(entry, "kind") === VoiceLogKinds.transcript
          && jsonString(entry, "clipId") === clipId && (jsonString(entry, "text") ?? "").includes(SPOKEN_WORD)), logged);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("an open microphone is counted and opens no ticket", async () => {
        const deadline = Date.now() + MICROPHONE_REPORT_MS;
        let logged = await voiceLogs(t, noisy);
        while (logged.length === 0 && Date.now() < deadline) {
          await t.sleep(POLL_MS);
          logged = await voiceLogs(t, noisy);
        }
        if (logged.length > 0) await t.sleep(NO_TICKET_MS);
        const failure = await microphone.close();
        t.require(failure === null, `${noisy.bot.username} could not keep the microphone open: ${failure ?? ""}`);
        logged = await voiceLogs(t, noisy);
        t.evidence("voice log", logged);
        t.check("the open microphone is logged once, without text", logged.length === 1
          && jsonString(logged[0], "kind") === VoiceLogKinds.disruptive && jsonString(logged[0], "text") === null, logged);
        const talking = (await Promise.all([clean, watched, unwatched].map(async (player) => voiceLogs(t, player)))).flat();
        t.check("talking normally is not counted", !talking.some((entry) => jsonString(entry, "kind") === VoiceLogKinds.disruptive), talking);
        const health = (await expectOk(t, "GET", LiveEndpoints.health)).json;
        t.evidence("health", health);
        t.check("the health lines count it", Number(jsonField(health, "disruptiveMicrophonesLastHour") ?? 0) >= 1, health);
        const [noisyTicket, unwatchedTicket] = await Promise.all([noisy, unwatched].map(async (player) => automodTicketNow(t, player.bot.username)));
        t.check("no automod ticket was opened", noisyTicket === null, noisyTicket);
        t.check("no automod ticket was opened for the player nobody watches", unwatchedTicket === null, unwatchedTicket);
        const unwatchedLog = await voiceLogs(t, unwatched);
        t.check("nothing the player nobody watches said was logged", unwatchedLog.length === 0, unwatchedLog);
        const sent = await transcribedSince(stub, transcribedBefore);
        t.evidence("transcribed audio", audioEvidence(sent));
        t.check("no noise was sent for transcription", sent.every((request) => request.audioBytes < smallestSegmentBytes("pink-noise")), audioEvidence(sent));
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("speech that broke no rule left nothing behind while the others talked", async () => {
        await leftNoText(t, clean);
        const added = (await t.env.storedObjects(VOICE_FOLDER)).filter((file) => !storedBefore.includes(file));
        const flaggedClips = new Set((await voiceLogs(t, watched)).flatMap((entry) => jsonString(entry, "clipId") ?? []));
        t.check("there are no more new voice files than clips of the flagged player", added.length <= flaggedClips.size, { added, flaggedClips: [...flaggedClips] });
      });

      await t.step("with live voice off a segment is refused", async () => {
        await saveVoice(t, LiveVoiceModes.off);
        const refused = await sendSegment(t, watched);
        for (const player of [clean, watched]) await send(t, "DELETE", LiveEndpoints.watch(player.voice.uuid));
        t.check("the backend answers 409 with its code", refused.status === HttpStatus.conflict && refused.code === LiveErrors.voiceOff, refused);
      });
    } finally {
      t.quitAllBots();
      await restoreVoice(t, original, transcriptionProvider);
    }
  },
});
