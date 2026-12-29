import { ConsoleCommands, Endpoints, PlayerCommands, PlayerNotices, RECORD_EVERY_PLAYER, VOICE_STAFF_CAPTURE_AUDIT, VoiceClipLines, VoiceTrackRoles } from "../../lib/contract/contract";
import { HttpStatus, jsonArray, jsonField, jsonString } from "../../lib/panel/http";
import { maxHeapMegabytes } from "../../lib/docker/jvm-heap";
import { reportOfferingVoice, reportThroughMenus } from "../../lib/bot/report-menus";
import { SETUP_REPLAY_CHOICE } from "../../lib/panel/setup-choices";
import { becomes, speakFrames } from "../../lib/voice/client";
import { speechThatOverfills } from "../../lib/voice/crowd-speech";
import { VOICE_BUFFER_LIMITS } from "../../lib/voice/recorder-limits";
import { OPUS_FRAME_MS, opusSample } from "../../lib/voice/samples";
import { COVERAGE, defineScenario, type ScenarioContext } from "../framework/framework";
import { needsMenus } from "../framework/applicability";
import { linkedOwnerBot, quitAndAwaitLeft } from "../join-support";
import { ownerSession } from "../session-support";
import { BUDGET_CROWD } from "./voice-budget-crowd";
import {
  bringTo,
  bufferState,
  clipServer,
  clipTracks,
  connectedServerFeatures,
  DEFAULT_EVIDENCE,
  HEARD_TIMEOUT_MS,
  isProxyTopology,
  joinSpeaker,
  setExempt,
  setVoiceEvidence,
  speakBuffered,
  type Speaker,
  speakTo,
  teleportAway,
  ticketVoiceClipIds,
  ticketVoiceClipIdsNow,
  VOICE_EVIDENCE_TOPOLOGIES,
} from "./voice-evidence-support";

const VOICE_HOST_OVERLOADED = /\[voicechat\] (?:Dropping voice chat packets! Your Server might be overloaded!|Packet queue has \d+ packets)/;
const NOTICE_TIMEOUT_MS = 15_000;
const EXEMPTION_PICKUP_MS = 75_000;
const NETWORK_LOBBY = "lobby";
const NETWORK_SURVIVAL = "survival";
const SHED_REPORT_MS = 60_000;
const EARLIER_SHED_CLEARS_MS = 75_000;
const HEARD_SAMPLE_MS = 4000;
const SHED_POLL_MS = 1000;
const SPEECH_AFTER_SHED_MS = 5000;
const NOTICE_QUIET_MS = 3000;
const LATE_CLIP_MS = 10_000;
const STAFF_CAPTURE_FRAMES = 75;

async function sleepUntil(t: ScenarioContext, at: number): Promise<void> {
  await t.sleep(Math.max(0, at - Date.now()));
}

async function serverFeatures(t: ScenarioContext, until: (features: unknown) => boolean, timeoutMs: number): Promise<unknown> {
  const deadline = Date.now() + timeoutMs;
  let features: unknown = null;
  while (Date.now() < deadline) {
    features = jsonField((await connectedServerFeatures(t))[0], "features");
    if (until(features)) return features;
    await t.sleep(1000);
  }
  return features;
}

function voiceFeature(features: unknown, field: string): unknown {
  return jsonField(jsonField(features, "voice"), field);
}

interface CrowdTalk {
  framesPerSpeaker: number[];
  endedAt: number;
}

async function talkUntilShed(t: ScenarioContext, crowd: readonly Speaker[], frames: number): Promise<CrowdTalk> {
  const enough = new AbortController();
  let endedAt: number | null = null;
  const talk = async (): Promise<CrowdTalk> => {
    const framesPerSpeaker = await Promise.all(crowd.map(async (speaker) => speakFrames(speaker.voice, BUDGET_CROWD.sample, frames, enough.signal)));
    endedAt = Date.now();
    return { framesPerSpeaker, endedAt };
  };
  const stopOnceShed = async (): Promise<void> => {
    while (endedAt === null) {
      if (voiceFeature(jsonField((await connectedServerFeatures(t))[0], "features"), "voiceBufferShed") === true) {
        await t.sleep(SPEECH_AFTER_SHED_MS);
        enough.abort();
        return;
      }
      await t.sleep(SHED_POLL_MS);
    }
  };
  const [talked] = await Promise.all([talk(), stopOnceShed()]);
  return talked;
}

async function withEvidence(t: ScenarioContext, body: () => Promise<void>): Promise<void> {
  await t.step("the owner has a panel session", async () => ownerSession(t));
  await t.step("voice evidence is turned on with the acknowledgement", async () => setVoiceEvidence(t, true));
  try {
    await body();
  } finally {
    await t.step("voice evidence is off again", async () => setVoiceEvidence(t, false));
  }
}

export const voiceNotice = defineScenario({
  name: "voice-notice",
  description:
    "a player is told voice chat can be recorded once they join voice, a player already in voice is told when evidence turns on, nobody is buffered before the notice, and a player exempt in the panel is never buffered or captured",
  topologies: VOICE_EVIDENCE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  async run(t: ScenarioContext) {
    await t.step("the owner has a panel session", async () => ownerSession(t));
    const early = await t.step("a player joins voice while evidence is off", async () => {
      const bot = await t.bot(t.playerName("VnE"));
      const since = bot.lastSeq;
      const voice = await t.voice(bot);
      return { bot, voice, since, joinedAt: Date.now() };
    });
    await t.step("speech while evidence is off is not buffered and brings no notice", async () => {
      await early.voice.speak("pangram", 100);
      t.expectMatch("the early player is not buffered", await bufferState(t, early.bot.username), VoiceClipLines.evidenceOff(early.bot.username));
      await sleepUntil(t, early.joinedAt + NOTICE_QUIET_MS);
      t.check("no processing notice while evidence is off", !early.bot.messagesSince(early.since).some((message) => PlayerNotices.voiceProcessingNotice.test(message.text)));
    });
    await t.step("voice evidence is turned on with the acknowledgement", async () => setVoiceEvidence(t, true));
    try {
      await t.step("the player already in voice is told once evidence turns on", async () => {
        await early.bot.awaitMessage(PlayerNotices.voiceProcessingNotice, NOTICE_TIMEOUT_MS, early.since);
      });
      await t.step("their speech is buffered after the notice", async () => speakBuffered(t, early, STAFF_CAPTURE_FRAMES));
      const late = await t.step("a player who joins voice now is told at once", async () => joinSpeaker(t, "VnL"));
      const spokeAt = await t.step("the player who was told at once talks", async () => {
        await late.voice.speak("probe", 50);
        return Date.now();
      });
      const exemptName = t.playerName("VnX");
      await t.step("a player exempt in the panel is never captured", async () => {
        const staff = await linkedOwnerBot(t);
        const first = await t.bot(exemptName);
        await setExempt(t, first.pluginChannels().uuid, true);
        t.quitBot(exemptName);
        const bot = await t.bot(exemptName);
        const voice = await t.voice(bot);
        if (!isProxyTopology(t)) {
          const deadline = Date.now() + EXEMPTION_PICKUP_MS;
          let state = "";
          while (Date.now() < deadline) {
            await voice.speak("pangram", 50);
            state = await bufferState(t, exemptName);
            if (VoiceClipLines.exempt(exemptName).test(state)) break;
            t.check("the exempt player is never buffered", !VoiceClipLines.buffered(exemptName).test(state), state);
            await t.sleep(2000);
          }
          t.expectMatch("the exempt player is reported exempt", state, VoiceClipLines.exempt(exemptName));
        }
        await voice.speak("pangram", 150);
        const since = staff.lastSeq;
        staff.chat(PlayerCommands.voiceClipCapture(exemptName, "harness exempt capture"));
        const line = await staff.awaitMessage(VoiceClipLines.outcome(exemptName), 120_000, since);
        t.require(!VoiceClipLines.panelUnreachable.test(line.text), `the capture answered "${line.text}"`);
        t.check("no clip of the exempt player is saved", !VoiceClipLines.ticketCreated(exemptName).test(line.text), line.text);
        await setExempt(t, voice.uuid, false);
      }, { timeoutMs: 240_000 });
      await t.step("the notice is shown once per session", async () => {
        await sleepUntil(t, spokeAt + NOTICE_QUIET_MS);
        const notices = late.bot.messagesSince(0).filter((message) => PlayerNotices.voiceProcessingNotice.test(message.text));
        t.check("the processing notice came exactly once", notices.length === 1, `${notices.length} notices`);
        t.check(`${late.bot.username} is still connected`, late.bot.connected);
      });
    } finally {
      await t.step("voice evidence is off again", async () => setVoiceEvidence(t, false));
    }
  },
});

export const voiceEvidence = defineScenario({
  name: "voice-evidence",
  description:
    "a report attaches a clip of what the reporter heard, a reporter who heard nothing gets no voice option, another reporter of the same speech gets a clip of their own, and a target who quit is still captured",
  topologies: VOICE_EVIDENCE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  unsupportedBy: needsMenus,
  async run(t: ScenarioContext) {
    await withEvidence(t, async () => {
      const target = await t.step("the reported player joins voice", async () => joinSpeaker(t, "VeT"));
      const reporter = await t.step("the reporter joins voice", async () => joinSpeaker(t, "VeR"));
      const second = await t.step("a second reporter joins voice", async () => joinSpeaker(t, "VeS"));
      await t.step("the reported player talks next to both reporters", async () => {
        await bringTo(t, target.bot, second.bot);
        await speakTo(t, target, reporter);
        t.check("the second reporter heard the target too", await becomes(() => second.voice.heardFrom(target.voice.uuid, 0).length > 0, HEARD_TIMEOUT_MS));
      });
      await t.step("the reporter answers", async () => speakTo(t, reporter, target));

      const first = await t.step("the report attaches a clip with the reporter's view", async () => {
        const outcome = await reportOfferingVoice(reporter.bot, target.bot.username);
        t.check("the confirm menu offers Attach Voice", outcome.voiceOffered);
        const clips = await ticketVoiceClipIds(t, outcome.ticketId, 1);
        t.require(clips[0], `ticket ${outcome.ticketId} has no voice clip`);
        const tracks = await clipTracks(t, clips[0]);
        t.check("the clip has the reported player's track", tracks.some((track) => track.role === VoiceTrackRoles.target && track.speakerUuid === target.voice.uuid), tracks);
        t.check("the clip has the reporter's track", tracks.some((track) => track.role === VoiceTrackRoles.reporter && track.speakerUuid === reporter.voice.uuid), tracks);
        return clips[0];
      }, { timeoutMs: 180_000 });

      await t.step("another reporter of the same speech gets a clip of their own", async () => {
        const outcome = await reportOfferingVoice(second.bot, target.bot.username);
        const clips = await ticketVoiceClipIds(t, outcome.ticketId, 1);
        t.require(clips[0], `ticket ${outcome.ticketId} has no voice clip`);
        t.check("the second report has its own clip", clips[0] !== first, { first, second: clips[0] });
        const tracks = await clipTracks(t, clips[0]);
        t.check("the clip has the second reporter's view", tracks.every((track) => track.role !== VoiceTrackRoles.reporter || track.speakerUuid === second.voice.uuid), tracks);
      }, { timeoutMs: 180_000 });

      const unheard = await t.step("a reporter who heard nothing gets no voice option", async () => {
        const far = await joinSpeaker(t, "VeF");
        await teleportAway(t, far.bot);
        const outcome = await reportOfferingVoice(far.bot, target.bot.username);
        t.check("the confirm menu offers no Attach Voice", !outcome.voiceOffered);
        return { ticketId: outcome.ticketId, reportedAt: Date.now() };
      }, { timeoutMs: 120_000 });

      await t.step("a target who quit is still captured", async () => {
        const late = await joinSpeaker(t, "VeQ");
        const ticket = await reportThroughMenus(late.bot, target.bot.username);
        await target.voice.speak("pangram", 150);
        await quitAndAwaitLeft(t, target.bot.username);
        await t.consoleExpect(ConsoleCommands.voiceClipAttach(ticket.ticketId, target.bot.username, "harness quit target"),
          VoiceClipLines.attached(target.bot.username, ticket.ticketId), { timeoutMs: 120_000 });
        const clips = await ticketVoiceClipIds(t, ticket.ticketId, 1);
        t.check("the ticket holds the departed player's clip", clips.length > 0, clips);
      }, { timeoutMs: 240_000 });

      await t.step("the report of the reporter who heard nothing never gets a clip", async () => {
        await sleepUntil(t, unheard.reportedAt + LATE_CLIP_MS);
        const clips = await ticketVoiceClipIdsNow(t, unheard.ticketId);
        t.check("the ticket has no voice clip", clips.length === 0, clips);
      });
    });
  },
});

export const voiceEvidenceNetwork = defineScenario({
  name: "voice-evidence-network",
  description: "on a network, a report filed after the reported player switched servers still attaches the clip from the server where they talked",
  topologies: ["network"],
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  unsupportedBy: needsMenus,
  async run(t: ScenarioContext) {
    await withEvidence(t, async () => {
      const target = await t.step("the reported player joins voice", async () => joinSpeaker(t, "VnT"));
      const reporter = await t.step("the reporter joins voice", async () => joinSpeaker(t, "VnR"));
      await t.step("the reported player talks to the reporter", async () => speakTo(t, target, reporter));
      await t.step(`the reported player moves to ${NETWORK_SURVIVAL}`, async () => {
        const switches = target.bot.serverSwitches;
        target.bot.chat(PlayerCommands.switchServer(NETWORK_SURVIVAL));
        await target.bot.awaitServerSwitch(switches);
      });
      await t.step("the report attaches the clip captured on the server where they talked", async () => {
        const outcome = await reportOfferingVoice(reporter.bot, target.bot.username);
        t.check("the confirm menu offers Attach Voice", outcome.voiceOffered);
        const clips = await ticketVoiceClipIds(t, outcome.ticketId, 1);
        t.require(clips[0], `ticket ${outcome.ticketId} has no voice clip`);
        t.check(`the clip comes from ${NETWORK_LOBBY}`, (await clipServer(t, clips[0])).toLowerCase() === NETWORK_LOBBY);
      }, { timeoutMs: 180_000 });
    });
  },
});

export const voiceEvidenceBudget = defineScenario({
  name: "voice-evidence-budget",
  description:
    "with more speakers than the smallest voice share holds, the buffer sheds without breaking a capture, and replays and voice together stay within a quarter of the heap",
  topologies: ["standalone"],
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  unsupportedBy: needsMenus,
  async run(t: ScenarioContext) {
    await t.step("the owner has a panel session", async () => ownerSession(t));
    try {
      await t.step("replays and voice both ask for their largest share", async () => {
        await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, memoryBudgetMb: VOICE_BUFFER_LIMITS.largestShareMb });
        await setVoiceEvidence(t, true, { ...DEFAULT_EVIDENCE, memoryShareMb: VOICE_BUFFER_LIMITS.largestShareMb });
      });
      await t.step("the shares the server reports stay inside the combined clamp", async () => {
        const features = await serverFeatures(t, (current) => Number(voiceFeature(current, "voiceMemoryShareMb") ?? 0) > 0, 60_000);
        const voiceMb = Number(voiceFeature(features, "voiceMemoryShareMb") ?? 0);
        const replayMb = Number(jsonField(features, "replayMemoryBudgetMb") ?? 0);
        const heapMb = await maxHeapMegabytes(t.env.server(t.coreServer).container);
        t.evidence("shares", { voiceMb, replayMb, heapMb, features });
        t.check("voice has a share", voiceMb > 0);
        t.check(`replays and voice together take at most a quarter of the ${String(heapMb)} MB heap`, voiceMb + replayMb <= heapMb / 4, { voiceMb, replayMb, heapMb });
      });
      await t.step("voice falls to its smallest share", async () => {
        await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, ...SETUP_REPLAY_CHOICE });
        await setVoiceEvidence(t, true, { ...DEFAULT_EVIDENCE, windowSeconds: BUDGET_CROWD.windowSeconds, memoryShareMb: BUDGET_CROWD.shareMb });
      });
      const target = await t.step("the reported player joins voice", async () => joinSpeaker(t, "VbT"));
      const reporter = await t.step("the reporter joins voice", async () => joinSpeaker(t, "VbR"));
      await t.step("the smallest share is in force and has shed nothing yet", async () => {
        const unshed = (features: unknown): boolean =>
          Number(voiceFeature(features, "voiceMemoryShareMb") ?? 0) === BUDGET_CROWD.shareMb && voiceFeature(features, "voiceBufferShed") !== true;
        const features = await serverFeatures(t, unshed, EARLIER_SHED_CLEARS_MS);
        t.check(`the server reports a voice share of ${String(BUDGET_CROWD.shareMb)} MB that has not shed`, unshed(features), features);
      }, { timeoutMs: EARLIER_SHED_CLEARS_MS + 30_000 });
      await t.step(`${String(BUDGET_CROWD.speakers)} more players talk until the share overflows`, async () => {
        const crowd: Speaker[] = [];
        for (let index = 0; index < BUDGET_CROWD.speakers; index += 1) crowd.push(await joinSpeaker(t, `Vb${String(index)}`));
        const speech = speechThatOverfills({ ...BUDGET_CROWD, sample: opusSample(BUDGET_CROWD.sample) });
        t.evidence("speech that overfills the share", speech);
        const talked = await talkUntilShed(t, crowd, speech.framesPerSpeaker);
        t.evidence("frames each player spoke", talked.framesPerSpeaker);
        const since = talked.endedAt - HEARD_SAMPLE_MS;
        t.evidence(`voice packets the reporter heard in the last ${String(HEARD_SAMPLE_MS / 1000)} seconds of the speech`, {
          heard: crowd.reduce((total, speaker) => total + reporter.voice.heardFrom(speaker.voice.uuid, since).length, 0),
          spoken: crowd.length * (HEARD_SAMPLE_MS / OPUS_FRAME_MS),
        });
      }, { timeoutMs: 300_000, ignoreProblems: [VOICE_HOST_OVERLOADED] });
      await t.step("the server reports that the voice buffer shed", async () => {
        const features = await serverFeatures(t, (current) => voiceFeature(current, "voiceBufferShed") === true, SHED_REPORT_MS);
        t.evidence("features after shedding", features);
        t.check("the voice buffer shed", voiceFeature(features, "voiceBufferShed") === true);
      }, { timeoutMs: SHED_REPORT_MS + 30_000 });
      await t.step("a report still attaches a clip after shedding", async () => {
        await speakTo(t, target, reporter);
        const outcome = await reportOfferingVoice(reporter.bot, target.bot.username);
        t.evidence("buffer state of the reported player", await bufferState(t, target.bot.username));
        t.check("the confirm menu offers Attach Voice", outcome.voiceOffered);
        const clips = await ticketVoiceClipIds(t, outcome.ticketId, 1);
        t.check("the ticket holds a voice clip", clips.length > 0, clips);
      }, { timeoutMs: 180_000 });
    } finally {
      await t.step("replays and voice are back to their setup choices", async () => {
        await t.instance.updateReplaySettings({ ...RECORD_EVERY_PLAYER, ...SETUP_REPLAY_CHOICE });
        await setVoiceEvidence(t, false);
      });
    }
  },
});

export const voiceStaffCapture = defineScenario({
  name: "voice-staff-capture",
  description: "staff save a player's recent voice to a new ticket with a reason, the console attaches it to an existing ticket, and both captures are in the audit log",
  topologies: VOICE_EVIDENCE_TOPOLOGIES,
  coverage: COVERAGE.perVoiceHost,
  voice: ["svc", "plasmo"],
  async run(t: ScenarioContext) {
    await withEvidence(t, async () => {
      const staff = await t.step("a linked staff member is online", async () => linkedOwnerBot(t));
      const target = await t.step("the player joins voice", async () => joinSpeaker(t, "VsT"));
      await t.step("the player talks", async () => speakBuffered(t, target, STAFF_CAPTURE_FRAMES));
      const ticketId = await t.step("staff capture the voice into a new ticket", async () => {
        const since = staff.lastSeq;
        staff.chat(PlayerCommands.voiceClipCapture(target.bot.username, "harness staff capture"));
        const line = await staff.awaitMessage(VoiceClipLines.outcome(target.bot.username), 120_000, since);
        const id = VoiceClipLines.ticketCreated(target.bot.username).exec(line.text)?.[1];
        t.require(id, `the capture answered "${line.text}"`);
        const clips = await ticketVoiceClipIds(t, id, 1);
        t.check("the new ticket holds the clip", clips.length > 0, clips);
        return id;
      }, { timeoutMs: 180_000 });
      await t.step("the console attaches another capture to the ticket", async () => {
        await target.voice.speak("pangram", STAFF_CAPTURE_FRAMES);
        await t.consoleExpect(ConsoleCommands.voiceClipAttach(ticketId, target.bot.username, "harness console capture"),
          VoiceClipLines.attached(target.bot.username, ticketId), { timeoutMs: 120_000 });
      }, { timeoutMs: 180_000 });
      await t.step("both captures are audited with their reason", async () => {
        const result = await t.instance.apiWithCredentials(Endpoints.auditLogs);
        t.require(result.status === HttpStatus.ok, `the audit log answered ${String(result.status)}`);
        const entries = jsonArray(result.json, "logs").map((entry) => jsonString(entry, "description") ?? jsonString(entry, "message") ?? "");
        const captures = entries.filter((entry) => VOICE_STAFF_CAPTURE_AUDIT.test(entry) && entry.includes(target.bot.username));
        t.evidence("voice capture audit entries", captures);
        t.check("the staff capture is audited", captures.some((entry) => entry.includes("harness staff capture")));
        t.check("the console capture is audited", captures.some((entry) => entry.includes("harness console capture")));
      });
    });
  },
});
