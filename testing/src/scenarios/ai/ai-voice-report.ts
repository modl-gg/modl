import { REPORT_TRANSCRIPTION_ACKNOWLEDGEMENT } from "../../lib/voice/acknowledgements";
import { AiEndpoints } from "../../lib/ai/ai-contract";
import {
  AI_STUB_PROVIDER,
  AiStub,
  PROBE_TRANSCRIPT,
  PROBE_TRANSCRIPTION_MODEL,
  TRANSCRIPTION_ROUTE,
  TRANSCRIPTION_STUB_PROVIDER,
  type StubRequest,
} from "../../lib/ai/ai-stub";
import { Endpoints, ReportTranscriptionModes, SettingsErrors, TranscriptStatuses, VoiceReportEndpoints } from "../../lib/contract/contract";
import { execInContainer, removeSidecar, startSidecar } from "../../lib/docker/docker";
import { HttpStatus, apiErrorCode, jsonArray, jsonField, jsonString } from "../../lib/panel/http";
import { decodeVoiceClipUpload, encodeVoiceClipUpload, encodeVoiceEvidence } from "../../lib/panel/minecraft-api";
import { reportOfferingVoice } from "../../lib/bot/report-menus";
import { offlineUuid, sleep } from "../../lib/util";
import { voiceClipFixture } from "../../lib/voice/voice-clip-fixture";
import {
  enableAutomation,
  readAiSettings,
  restoreAiSettings,
  ROOMY_AI_LIMITS,
  setAiLimits,
  setModeration,
  ticketOf,
  ticketWithAnalysis,
  type OriginalAiSettings,
} from "./ai-support";
import { needsMenus } from "../framework/applicability";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { expectOk, ownerSession, send } from "../session-support";
import { joinSpeaker, saveVoiceEvidence, speakTo, ticketVoiceClipIds, voiceFeatureReaches } from "../voice/voice-evidence-support";

const STUB_TRANSCRIPTION_MODEL = "stub-whisper";
const STUB_TRANSCRIPT = "modl transcription test";
const SERVER_NAME = "voice-report";
const CASE_TIMEOUT_MS = 240_000;
const ANALYSIS_TIMEOUT_MS = 120_000;
const POLL_MS = 1000;
const CLIP_LEAD_MS = 30_000;

const SPEACHES_IMAGE = "ghcr.io/speaches-ai/speaches:0.8.3-cpu@sha256:21e3df06d842fb7802ab470dd77c25f0e8c0d22950e8d8c6ae886e851af53ef8";
const SPEACHES_ALIAS = "speaches";
const SPEACHES_PORT = 8000;
const SPEACHES_MODEL = "Systran/faster-whisper-tiny.en";
const SPEACHES_READY_TIMEOUT_MS = 600_000;
const PROBE_WORD = /banana/i;

interface OriginalSettings {
  ai: OriginalAiSettings;
  transcriptionActiveProvider: string;
  evidenceEnabled: boolean;
}

interface FiledVoiceReport {
  ticketId: string;
  clipId: string;
  durationMs: number;
}

async function readOriginal(t: ScenarioContext): Promise<OriginalSettings> {
  const ai = await readAiSettings(t);
  const transcription = (await expectOk(t, "GET", VoiceReportEndpoints.transcriptionSettings)).json;
  const voice = (await expectOk(t, "GET", Endpoints.voiceChatSettings)).json;
  return {
    ai,
    transcriptionActiveProvider: jsonString(transcription, "activeProvider") ?? "",
    evidenceEnabled: jsonField(jsonField(voice, "data"), "evidenceEnabled") === true,
  };
}

interface VoiceReportChoices {
  readonly analyzeVoiceReports: boolean;
  readonly allowAutomatedActionsFromVoice: boolean;
}

async function setVoiceReports(t: ScenarioContext, mode: string, choices: VoiceReportChoices): Promise<void> {
  const current = (await expectOk(t, "GET", AiEndpoints.moderation)).json;
  await expectOk(t, "PATCH", VoiceReportEndpoints.aiModerationDataFlow, {
    expectedVersion: jsonField(current, "version") ?? 0,
    reportTranscription: mode,
    analyzeVoiceReports: choices.analyzeVoiceReports,
    acknowledgements: mode === ReportTranscriptionModes.off ? [] : [REPORT_TRANSCRIPTION_ACKNOWLEDGEMENT],
  });
  await setModeration(t, { allowAutomatedActionsFromVoice: choices.allowAutomatedActionsFromVoice });
}

async function connectStubs(t: ScenarioContext, stub: AiStub, aiModel: string, transcriptionModel: string): Promise<void> {
  await setAiLimits(t, ROOMY_AI_LIMITS);
  await expectOk(t, "PUT", AiEndpoints.connection(AI_STUB_PROVIDER), stub.connection({ model: aiModel }));
  await expectOk(t, "PUT", VoiceReportEndpoints.transcriptionConnection(TRANSCRIPTION_STUB_PROVIDER), stub.connection({ model: transcriptionModel }));
  await saveVoiceEvidence(t, true);
  await enableAutomation(t);
}

async function restore(t: ScenarioContext, original: OriginalSettings): Promise<void> {
  try {
    await setVoiceReports(t, ReportTranscriptionModes.off, { analyzeVoiceReports: false, allowAutomatedActionsFromVoice: false });
    await send(t, "DELETE", VoiceReportEndpoints.transcriptionConnection(TRANSCRIPTION_STUB_PROVIDER));
    await expectOk(t, "PUT", VoiceReportEndpoints.transcriptionSettings, { activeProvider: original.transcriptionActiveProvider });
    await saveVoiceEvidence(t, original.evidenceEnabled);
  } finally {
    await restoreAiSettings(t, original.ai);
  }
}

async function minecraftProtobuf(t: ScenarioContext, path: string, body: Uint8Array): Promise<Buffer> {
  const result = await t.instance.apiWithCredentials(path, { method: "POST", auth: "api-key", protobuf: body, timeoutMs: 60_000 });
  t.require(result.status === HttpStatus.ok, `POST ${path} returned ${result.status}: ${result.text.slice(0, 400)}`);
  return result.bytes;
}

async function knownPlayer(t: ScenarioContext, label: string): Promise<{ name: string; uuid: string }> {
  const { username } = await t.bot(t.playerName(label));
  return { name: username, uuid: offlineUuid(username) };
}

async function fileVoiceReport(t: ScenarioContext, label: string): Promise<FiledVoiceReport> {
  const target = await knownPlayer(t, `${label}T`);
  const reporter = await knownPlayer(t, `${label}R`);
  const created = await t.instance.apiWithCredentials(VoiceReportEndpoints.minecraftTickets, {
    method: "POST",
    auth: "api-key",
    json: {
      creatorUuid: reporter.uuid,
      creatorName: reporter.name,
      type: "player",
      subject: `${target.name} is abusive in voice chat`,
      description: "Keeps shouting at people in voice chat.",
      reportedPlayerUuid: target.uuid,
      reportedPlayerName: target.name,
      priority: "normal",
      createdServer: SERVER_NAME,
    },
  });
  const ticketId = jsonString(created.json, "ticketId") ?? jsonString(created.json, "id");
  t.require(created.status === HttpStatus.ok && ticketId, `creating the report returned ${created.status}: ${created.text.slice(0, 400)}`);
  const clip = voiceClipFixture(target, reporter, Date.now() - CLIP_LEAD_MS, SERVER_NAME);
  const upload = decodeVoiceClipUpload(await minecraftProtobuf(t, Endpoints.minecraftVoiceClipUpload, encodeVoiceClipUpload(clip, SERVER_NAME)));
  const put = await t.instance.api(upload.uploadUrl, { method: "PUT", auth: "none", headers: { ...upload.headers }, octets: clip.bytes, timeoutMs: 60_000 });
  t.require(put.status >= 200 && put.status < 300, `uploading the clip returned ${put.status}`);
  await minecraftProtobuf(t, Endpoints.minecraftVoiceClipConfirm(upload.clipId), new Uint8Array());
  await minecraftProtobuf(t, Endpoints.minecraftTicketEvidence(ticketId), encodeVoiceEvidence(upload.clipId));
  return { ticketId, clipId: upload.clipId, durationMs: clip.manifest.durationMs };
}

async function transcriptOf(t: ScenarioContext, report: FiledVoiceReport): Promise<unknown> {
  return (await expectOk(t, "GET", VoiceReportEndpoints.transcript(report.clipId))).json;
}

function segmentsOf(transcript: unknown): unknown[] {
  return jsonArray(transcript, "segments");
}

function transcriptionUnderWay(transcript: unknown): boolean {
  return jsonArray(transcript, "tracks").some((track) => {
    const status = jsonString(track, "status");
    return status === TranscriptStatuses.queued || status === TranscriptStatuses.running;
  });
}

function transcribedTracks(transcript: unknown): number {
  return jsonArray(transcript, "tracks").filter((track) => jsonString(track, "status") === TranscriptStatuses.done).length;
}

async function awaitTranscript(t: ScenarioContext, report: FiledVoiceReport): Promise<unknown> {
  const deadline = Date.now() + ANALYSIS_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const transcript = await transcriptOf(t, report);
    if (segmentsOf(transcript).length > 0 && !transcriptionUnderWay(transcript)) return transcript;
    await sleep(POLL_MS);
  }
  return t.fail(`clip ${report.clipId} was never transcribed`);
}

async function awaitAnalysis(t: ScenarioContext, report: FiledVoiceReport): Promise<unknown> {
  const ticket = await ticketWithAnalysis(t, report.ticketId, ANALYSIS_TIMEOUT_MS);
  t.require(ticket !== null, `ticket ${report.ticketId} received no AI analysis`);
  return ticket;
}

function transcriptionRequests(requests: readonly StubRequest[]): StubRequest[] {
  return requests.filter((request) => request.path === TRANSCRIPTION_ROUTE);
}

async function requestsSince(stub: AiStub, count: number): Promise<StubRequest[]> {
  return (await stub.requests()).slice(count);
}

async function reportSecondsToday(t: ScenarioContext): Promise<number> {
  const settings = (await expectOk(t, "GET", VoiceReportEndpoints.transcriptionSettings)).json;
  return Number(jsonField(jsonField(settings, "health"), "reportSecondsToday") ?? 0);
}

async function checkCharged(t: ScenarioContext, report: FiledVoiceReport, secondsBefore: number, transcriptions: number): Promise<void> {
  const charged = (await reportSecondsToday(t)) - secondsBefore;
  t.check("the ledger was charged", charged > 0, charged);
  t.check("the ledger charged no more than the submitted speech",
    charged <= Math.ceil(report.durationMs / 1000) * Math.max(1, transcriptions), { charged, transcriptions });
}

async function clipDurationMs(t: ScenarioContext, clipId: string): Promise<number> {
  return Number(jsonField((await expectOk(t, "GET", Endpoints.voiceClip(clipId))).json, "durationMs") ?? 0);
}

async function checkOnlyTranscribed(t: ScenarioContext, stub: AiStub, requestsBefore: number, transcript: unknown): Promise<void> {
  const sent = transcriptionRequests(await requestsSince(stub, requestsBefore));
  t.check("one transcription was requested for each finished track of this clip and none for another clip",
    sent.length === transcribedTracks(transcript), { sent, transcript });
}

function voiceQuotes(analysis: unknown): unknown[] {
  return jsonArray(analysis, "quotes").filter((quote) => jsonField(quote, "voice") !== undefined);
}

async function withVoiceStubs(t: ScenarioContext, aiModel: string, body: (stub: AiStub) => Promise<void>,
  transcriptionModel = STUB_TRANSCRIPTION_MODEL): Promise<void> {
  await t.step("the owner has a panel session", async () => ownerSession(t));
  const original = await t.step("the current settings are read", async () => readOriginal(t));
  try {
    const stub = await t.step("the AI stub starts and is connected for chat and transcription", async () => {
      const started = await AiStub.start(t.env.state.project);
      await connectStubs(t, started, aiModel, transcriptionModel);
      return started;
    }, { timeoutMs: CASE_TIMEOUT_MS });
    await body(stub);
  } finally {
    try {
      await t.step("the settings are restored", async () => restore(t, original), { timeoutMs: CASE_TIMEOUT_MS, allowConsoleErrors: true });
    } finally {
      await AiStub.stop(t.env.state.project);
    }
  }
}

async function checkReadiness(t: ScenarioContext): Promise<void> {
  await t.step("the AI moderation page reports transcription and voice analysis ready", async () => {
    const moderation = (await expectOk(t, "GET", AiEndpoints.moderation)).json;
    t.check("transcription is ready", jsonField(moderation, "transcriptionReady") === true, moderation);
    t.check("voice analysis is ready", jsonField(moderation, "voiceAnalysisReady") === true, moderation);
    t.check("automated voice actions are supported", jsonField(moderation, "voiceActionsSupported") === true, moderation);
    const acknowledged = jsonArray(moderation, "acknowledgements")
      .some((entry) => jsonString(entry, "kind") === REPORT_TRANSCRIPTION_ACKNOWLEDGEMENT.kind);
    if (acknowledged) return;
    const refused = await send(t, "PATCH", VoiceReportEndpoints.aiModerationDataFlow, {
      expectedVersion: jsonField(moderation, "version") ?? 0,
      reportTranscription: ReportTranscriptionModes.auto,
    });
    t.check("turning transcription on without the acknowledgement is refused", refused.status === HttpStatus.badRequest
      && apiErrorCode(refused) === SettingsErrors.acknowledgementRequired, refused.json);
  });
}

export const aiVoiceReportApi = defineScenario({
  name: "ai-voice-report-api",
  description: "a voice-only report filed through the minecraft API is transcribed by the stub, analysed only afterwards, charged by submitted seconds, and applied when every voice condition holds",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    await withVoiceStubs(t, "stub-violation", async (stub) => {
      await checkReadiness(t);
      await t.step("voice reports are transcribed on arrival and analysed", async () => {
        await setVoiceReports(t, ReportTranscriptionModes.auto, { analyzeVoiceReports: true, allowAutomatedActionsFromVoice: true });
      });

      await t.step("a voice-only report waits for its transcript and is then analysed from it", async () => {
        const secondsBefore = await reportSecondsToday(t);
        const before = (await stub.requests()).length;
        const report = await fileVoiceReport(t, "Vo");
        const transcript = await awaitTranscript(t, report);
        t.evidence("transcript", transcript);
        const segments = segmentsOf(transcript);
        t.check("the target track holds the stub transcript", segments.some((segment) => jsonString(segment, "text") === STUB_TRANSCRIPT), segments);
        const ticket = await awaitAnalysis(t, report);
        t.evidence("ticket", ticket);
        const analysis = jsonField(ticket, "aiAnalysis");
        const quotes = voiceQuotes(analysis);
        t.check("the verdict quotes the reported player's voice", quotes.length > 0, analysis);
        t.check("the quote names the clip", quotes.every((quote) => jsonString(jsonField(quote, "voice"), "clipId") === report.clipId), quotes);
        t.check("the verdict is applied automatically", jsonField(analysis, "wasAppliedAutomatically") === true, analysis);
        const sent = await requestsSince(stub, before);
        const transcriptions = transcriptionRequests(sent);
        t.check("the clip was sent for transcription", transcriptions.length > 0, sent);
        t.check("the transcription requests used the stub model", transcriptions.every((request) => request.model === STUB_TRANSCRIPTION_MODEL), transcriptions);
        await checkCharged(t, report, secondsBefore, transcriptions.length);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      const requestsBeforeAsking = await t.step("a clip transcribed once is not queued again when staff ask for its transcript", async () => {
        const report = await fileVoiceReport(t, "Vr");
        await awaitTranscript(t, report);
        const before = (await stub.requests()).length;
        const again = await send(t, "POST", VoiceReportEndpoints.transcribe(report.clipId), { allTracks: false });
        t.check("the manual request answers", again.status === HttpStatus.ok, again.json);
        const transcript = await transcriptOf(t, report);
        t.check("no track waits for another transcription", !transcriptionUnderWay(transcript), transcript);
        return before;
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("without automated voice actions the voice verdict stays a suggestion, and only this newer clip was sent for transcription", async () => {
        await setVoiceReports(t, ReportTranscriptionModes.auto, { analyzeVoiceReports: true, allowAutomatedActionsFromVoice: false });
        const report = await fileVoiceReport(t, "Vs");
        const analysis = jsonField(await awaitAnalysis(t, report), "aiAnalysis");
        t.check("the verdict quotes voice", voiceQuotes(analysis).length > 0, analysis);
        t.check("it is not applied", jsonField(analysis, "wasAppliedAutomatically") !== true, analysis);
        await checkOnlyTranscribed(t, stub, requestsBeforeAsking, await awaitTranscript(t, report));
      }, { timeoutMs: CASE_TIMEOUT_MS });
    });
  },
});

export const aiVoiceReportOnOpen = defineScenario({
  name: "ai-voice-report-on-open",
  description: "with transcription on open, nothing is transcribed until a staff session opens the report, which then is transcribed and analysed",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    await withVoiceStubs(t, "stub-low", async (stub) => {
      await t.step("voice reports are transcribed when staff open them", async () => {
        await setVoiceReports(t, ReportTranscriptionModes.onOpen, { analyzeVoiceReports: true, allowAutomatedActionsFromVoice: false });
      });

      const report = await t.step("a voice-only report stays untranscribed while staff open only a newer one", async () => {
        const before = (await stub.requests()).length;
        const filed = await fileVoiceReport(t, "Oo");
        const newer = await fileVoiceReport(t, "Oc");
        await ticketOf(t, newer.ticketId);
        const newerTranscript = await awaitTranscript(t, newer);
        await awaitAnalysis(t, newer);
        const transcript = await transcriptOf(t, filed);
        t.check("no segment exists", segmentsOf(transcript).length === 0, transcript);
        const tracks = jsonArray(transcript, "tracks");
        t.check("every track is not requested", tracks.length > 0
          && tracks.every((track) => jsonString(track, "status") === TranscriptStatuses.notRequested), tracks);
        await checkOnlyTranscribed(t, stub, before, newerTranscript);
        return filed;
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("opening the report transcribes the clip and then analyses it", async () => {
        const opened = await ticketOf(t, report.ticketId);
        t.evidence("opened", opened);
        const analysisBefore = jsonField(opened, "aiAnalysis");
        t.check("the report had no analysis when it was opened", !jsonString(analysisBefore, "analysis"), analysisBefore);
        const transcript = await awaitTranscript(t, report);
        const target = jsonArray(transcript, "tracks").find((track) => jsonString(track, "status") === TranscriptStatuses.done);
        t.check("the target track is done", target !== undefined, transcript);
        const analysis = jsonField(await awaitAnalysis(t, report), "aiAnalysis");
        t.check("the low confidence verdict is a suggestion", jsonField(analysis, "wasAppliedAutomatically") !== true, analysis);
      }, { timeoutMs: CASE_TIMEOUT_MS });
    });
  },
});

export const aiVoiceReport = defineScenario({
  name: "ai-voice-report",
  description:
    "one player talks in voice chat, a player who heard them files a report with the voice attached, and the clip is transcribed, analysed into a suggestion that quotes the phrase, and charged by submitted seconds",
  topologies: ["standalone"],
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  unsupportedBy: needsMenus,
  async run(t: ScenarioContext) {
    await withVoiceStubs(t, "stub-violation", async (stub) => {
      await t.step("voice reports are transcribed on arrival and only suggested", async () => {
        await setVoiceReports(t, ReportTranscriptionModes.auto, { analyzeVoiceReports: true, allowAutomatedActionsFromVoice: false });
        await voiceFeatureReaches(t, "voiceEvidenceActive", true);
      });
      const target = await t.step("the reported player joins voice", async () => joinSpeaker(t, "AvT"));
      const reporter = await t.step("the reporter joins voice", async () => joinSpeaker(t, "AvR"));
      await t.step("the reported player says the phrase to the reporter", async () => speakTo(t, target, reporter, "probe"));

      const secondsBefore = await t.step("the ledger is read", async () => reportSecondsToday(t));
      const report = await t.step("the report attaches the voice clip", async () => {
        const outcome = await reportOfferingVoice(reporter.bot, target.bot.username);
        t.check("the confirm menu offers Attach Voice", outcome.voiceOffered);
        const [clipId] = await ticketVoiceClipIds(t, outcome.ticketId, 1);
        t.require(clipId, `ticket ${outcome.ticketId} has no voice clip`);
        return { ticketId: outcome.ticketId, clipId, durationMs: await clipDurationMs(t, clipId) };
      }, { timeoutMs: CASE_TIMEOUT_MS });

      const lines = await t.step("the clip is transcribed", async () => {
        const segments = segmentsOf(await awaitTranscript(t, report));
        t.evidence("segments", segments);
        const spoken = segments.filter((segment) => jsonString(segment, "text") === PROBE_TRANSCRIPT);
        t.check("the transcript holds the spoken phrase", spoken.length > 0, segments);
        return spoken.map((segment) => jsonString(segment, "lineKey"));
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("the ticket carries a suggestion that quotes the phrase", async () => {
        const analysis = jsonField(await awaitAnalysis(t, report), "aiAnalysis");
        t.evidence("analysis", analysis);
        const quoted = voiceQuotes(analysis).map((quote) => jsonField(quote, "voice"));
        t.check("a quote names the reported player's line in the clip", quoted.some((quote) => jsonString(quote, "clipId") === report.clipId
          && jsonString(quote, "speakerUuid") === target.voice.uuid && lines.includes(jsonString(quote, "lineKey"))), quoted);
        t.check("an action is suggested", jsonField(analysis, "suggestedAction") !== undefined, analysis);
        t.check("it is not applied", jsonField(analysis, "wasAppliedAutomatically") !== true, analysis);
      }, { timeoutMs: CASE_TIMEOUT_MS });

      await t.step("the ledger is charged by the submitted seconds", async () => {
        const transcriptions = await stub.transcriptions();
        t.check("the clip was sent for transcription", transcriptions.length > 0, transcriptions);
        await checkCharged(t, report, secondsBefore, transcriptions.length);
      });
      t.quitAllBots();
    }, PROBE_TRANSCRIPTION_MODEL);
  },
});

function speachesContainer(project: string): string {
  return `${project}-${SPEACHES_ALIAS}`;
}

async function awaitSpeaches(t: ScenarioContext, container: string): Promise<void> {
  const deadline = Date.now() + SPEACHES_READY_TIMEOUT_MS;
  const download = ["python", "-c",
    `import urllib.request;urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:${String(SPEACHES_PORT)}/v1/models/${encodeURIComponent(SPEACHES_MODEL)}',method='POST'),timeout=550)`];
  while (Date.now() < deadline) {
    if ((await execInContainer(container, download, { allowFailure: true, timeoutMs: SPEACHES_READY_TIMEOUT_MS })).code === 0) return;
    await sleep(5000);
  }
  t.fail(`${container} did not download ${SPEACHES_MODEL}`);
}

export const transcriptionReal = defineScenario({
  name: "transcription-real",
  description: "a real Speaches server with faster-whisper tiny.en transcribes the bundled probe clip through the panel's connection test",
  topologies: ["standalone"],
  coverage: COVERAGE.once,
  async run(t: ScenarioContext) {
    await t.step("the owner has a panel session", async () => ownerSession(t));
    const container = speachesContainer(t.env.state.project);
    try {
      await t.step("Speaches starts with the tiny.en model", async () => {
        await startSidecar({
          name: container,
          image: SPEACHES_IMAGE,
          network: `${t.env.state.project}_default`,
          alias: SPEACHES_ALIAS,
          user: "1000:1000",
          volumes: [],
          environment: { HF_HOME: "/tmp/huggingface", HOME: "/tmp" },
          command: ["uvicorn", "--factory", "speaches.main:create_app", "--host", "0.0.0.0", "--port", String(SPEACHES_PORT)],
          tmpfs: ["/tmp:size=2g"],
          memory: "3g",
        });
        await awaitSpeaches(t, container);
      }, { timeoutMs: SPEACHES_READY_TIMEOUT_MS + 60_000 });

      await t.step("the connection test returns the probe phrase", async () => {
        const result = await expectOk(t, "POST", VoiceReportEndpoints.transcriptionTest, {
          connection: {
            connection: { provider: TRANSCRIPTION_STUB_PROVIDER, baseUrl: `http://${SPEACHES_ALIAS}:${String(SPEACHES_PORT)}/v1`, model: SPEACHES_MODEL },
            languages: ["en"],
          },
        });
        t.evidence("test", result.json);
        t.check("the test succeeds", jsonField(result.json, "success") === true, result.json);
        t.check("the transcript names the probe word", PROBE_WORD.test(jsonString(result.json, "text") ?? ""), result.json);
      }, { timeoutMs: CASE_TIMEOUT_MS });
    } finally {
      await removeSidecar(container);
    }
  },
});
