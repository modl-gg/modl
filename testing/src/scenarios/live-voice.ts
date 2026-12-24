import { LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT } from "../lib/acknowledgements";
import { AiStub, PROBE_TRANSCRIPTION_MODEL } from "../lib/ai-stub";
import { Endpoints, VoiceReportEndpoints } from "../lib/contract";
import { HttpStatus, jsonArray, jsonField, jsonObject, jsonString } from "../lib/http";
import {
  AutomodDecisions,
  LiveEndpoints,
  LiveErrors,
  LiveOutcomeModes,
  LiveRuleActions,
  LiveVoiceModes,
  LiveVoiceScopes,
  VoiceLogKinds,
} from "../lib/live-contract";
import { encodeVoiceSegment } from "../lib/minecraft-api";
import { sleep } from "../lib/util";
import { oggSample } from "../lib/voice/samples";
import { COVERAGE, defineScenario, type ScenarioContext } from "./framework";
import {
  awaitEpisodes,
  CHAT_ABUSE,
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
import { expectOk, send } from "./support";
import { clipTracks, joinSpeaker, playServer, voiceFeatureReaches, VOICE_EVIDENCE_TOPOLOGIES, type Speaker } from "./voice-evidence-support";

const TRANSCRIPTION_PROVIDER = "speaches";
const SPOKEN_WORD = "banana";
const UNSPOKEN_WORD = "harnessquietterm";
const VOICE_FOLDER = "voice";
const CASE_TIMEOUT_MS = 240_000;
const SPEECH_TIMEOUT_MS = 120_000;
const SEGMENT_SETTLE_MS = 15_000;
const POLL_MS = 1000;
const METER_ROUNDS = 3;
const NO_TICKET_MS = 10_000;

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
  await expectOk(t, "PUT", VoiceReportEndpoints.transcriptionConnection(TRANSCRIPTION_PROVIDER), stub.connection({ model: PROBE_TRANSCRIPTION_MODEL }));
}

async function restoreVoice(t: ScenarioContext, original: OriginalLive, transcriptionProvider: string): Promise<void> {
  try {
    await t.step("the voice settings are restored", async () => {
      await saveVoice(t, jsonString(original.data, "voiceMode") ?? LiveVoiceModes.off, jsonObject(original.data, "voice") ?? WATCH_LIST_VOICE);
      await send(t, "DELETE", VoiceReportEndpoints.transcriptionConnection(TRANSCRIPTION_PROVIDER));
      await expectOk(t, "PUT", VoiceReportEndpoints.transcriptionSettings, { activeProvider: transcriptionProvider });
    }, { allowConsoleErrors: true });
  } finally {
    await stopStub(t, original);
  }
}

async function sendSegment(t: ScenarioContext, speaker: Speaker): Promise<{ status: number; body: string }> {
  const result = await t.instance.apiWithCredentials(Endpoints.minecraftVoiceSegments, {
    method: "POST",
    auth: "api-key",
    protobuf: encodeVoiceSegment(speaker.voice.uuid, playServer(t), oggSample("probe")),
  });
  return { status: result.status, body: result.text.slice(0, 400) };
}

async function voiceLogs(t: ScenarioContext, speaker: Speaker): Promise<unknown[]> {
  return jsonArray((await expectOk(t, "GET", Endpoints.playerVoiceLogs(speaker.voice.uuid))).json, "entries");
}

async function speakUntil<T>(t: ScenarioContext, speaker: Speaker, missing: string, result: () => Promise<T | null>): Promise<T> {
  const deadline = Date.now() + SPEECH_TIMEOUT_MS;
  while (Date.now() < deadline) {
    await speaker.voice.speak("probe");
    await sleep(POLL_MS * 2);
    const found = await result();
    if (found !== null) return found;
  }
  return t.fail(`${speaker.bot.username} talked for ${String(SPEECH_TIMEOUT_MS / 1000)} seconds, but ${missing}`);
}

export const liveVoice = defineScenario({
  name: "live-voice",
  description:
    "live voice moderation transcribes only watched players, stores nothing that is not flagged, turns a flagged phrase into a clip on an automod episode without punishing, refuses segments of unwatched players, and counts an open microphone",
  topologies: VOICE_EVIDENCE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  async run(t: ScenarioContext) {
    const original = await t.step("the current live moderation settings are read", async () => readOriginal(t));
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

      const watched = await t.step("the watched player joins voice and is told", async () => joinSpeaker(t, "LvW"));
      const unwatched = await t.step("another player joins voice and is told", async () => joinSpeaker(t, "LvU"));
      const storedBefore = await t.step("the stored voice files are listed", async () => t.env.storedObjects(VOICE_FOLDER));

      await t.step("the speech of a player nobody watches is never transcribed", async () => {
        const before = (await stub.transcriptions()).length;
        for (let round = 0; round < 3; round += 1) await unwatched.voice.speak("probe");
        await t.sleep(SEGMENT_SETTLE_MS);
        const sent = (await stub.transcriptions()).slice(before);
        t.check("nothing was sent for transcription", sent.length === 0, sent);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("a segment of an unwatched player is refused", async () => {
        const refused = await sendSegment(t, unwatched);
        t.check("the backend answers 403 with its code", refused.status === HttpStatus.forbidden && refused.body.includes(LiveErrors.speakerRefused), refused);
      });

      await t.step("staff watch the first player", async () => {
        await expectOk(t, "POST", LiveEndpoints.watch(watched.voice.uuid), { hours: 1, reason: "harness live voice" });
      });

      await t.step("speech that breaks no rule is transcribed and leaves nothing behind", async () => {
        const before = (await stub.transcriptions()).length;
        await speakUntil(t, watched, "nothing was transcribed", async () => (await stub.transcriptions())[before] ?? null);
        await t.sleep(SEGMENT_SETTLE_MS);
        const stored = await t.env.storedObjects(VOICE_FOLDER);
        t.check("no audio was stored", stored.length === storedBefore.length, { storedBefore, stored });
        t.check("no text was logged", (await voiceLogs(t, watched)).length === 0);
        t.check("no automod ticket was opened", await findAutomodTicket(t, watched.bot.username, POLL_MS) === null);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      const episode = await t.step("a flagged phrase opens an automod ticket with an episode", async () => {
        await setTerm(t, SPOKEN_WORD);
        const ticketId = await speakUntil(t, watched, "no automod ticket was opened", async () =>
          findAutomodTicket(t, watched.bot.username, POLL_MS));
        const episodes = await awaitEpisodes(t, ticketId, 1);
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
        for (let round = 0; round < METER_ROUNDS; round += 1) await unwatched.voice.speak("pink-noise");
        const deadline = Date.now() + SEGMENT_SETTLE_MS;
        let logged = await voiceLogs(t, unwatched);
        while (logged.length === 0 && Date.now() < deadline) {
          await t.sleep(POLL_MS);
          logged = await voiceLogs(t, unwatched);
        }
        t.evidence("voice log", logged);
        t.check("the open microphone is logged once, without text", logged.length === 1
          && jsonString(logged[0], "kind") === VoiceLogKinds.disruptive && jsonString(logged[0], "text") === null, logged);
        t.check("talking normally is not counted", !(await voiceLogs(t, watched)).some((entry) => jsonString(entry, "kind") === VoiceLogKinds.disruptive));
        const health = (await expectOk(t, "GET", LiveEndpoints.health)).json;
        t.evidence("health", health);
        t.check("the health lines count it", Number(jsonField(health, "disruptiveMicrophonesLastHour") ?? 0) >= 1, health);
        t.check("no automod ticket was opened", await findAutomodTicket(t, unwatched.bot.username, NO_TICKET_MS) === null);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("with live voice off a segment is refused", async () => {
        await saveVoice(t, LiveVoiceModes.off);
        const refused = await sendSegment(t, watched);
        await send(t, "DELETE", LiveEndpoints.watch(watched.voice.uuid));
        t.check("the backend answers 409 with its code", refused.status === HttpStatus.conflict && refused.body.includes(LiveErrors.voiceOff), refused);
      });
    } finally {
      t.quitAllBots();
      await restoreVoice(t, original, transcriptionProvider);
    }
  },
});
