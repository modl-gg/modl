import { becomes, type VoiceClient } from "../../lib/voice/client";

export type VoiceOutcome = "heard" | "silent" | "unanswered";
export type ProbedVoice = Pick<VoiceClient, "uuid" | "speak" | "heardFrom">;

export interface VoicePair {
  speaker: ProbedVoice;
  listener: ProbedVoice;
}

const PROBE_FRAMES = 25;
const FENCE_FRAMES = 10;
const ANSWER_MS = 4000;
const REORDER_GRACE_MS = 500;
const SILENT_PROBES = 3;

export async function hearsSpeech({ speaker, listener }: VoicePair): Promise<boolean> {
  const since = Date.now();
  await speaker.speak("probe", PROBE_FRAMES);
  return becomes(() => listener.heardFrom(speaker.uuid, since).length > 0, ANSWER_MS);
}

export async function probeVoice({ speaker, listener }: VoicePair): Promise<VoiceOutcome> {
  const since = Date.now();
  const heard = (): boolean => listener.heardFrom(speaker.uuid, since).length > 0;
  await speaker.speak("probe", PROBE_FRAMES);
  if (heard()) return "heard";
  const fencedAt = Date.now();
  await listener.speak("probe", FENCE_FRAMES);
  const answered = await becomes(() => heard() || speaker.heardFrom(listener.uuid, fencedAt).length > 0, ANSWER_MS);
  if (await becomes(heard, answered ? REORDER_GRACE_MS : 0)) return "heard";
  return answered ? "silent" : "unanswered";
}

export async function voiceSettlesTo(pair: VoicePair, wanted: "heard" | "silent", timeoutMs: number): Promise<VoiceOutcome> {
  const deadline = Date.now() + timeoutMs;
  for (;;) {
    const outcome = await probeVoice(pair);
    if (outcome === wanted || Date.now() >= deadline) return outcome;
  }
}

export async function voiceStaysSilent(pair: VoicePair, timeoutMs: number): Promise<VoiceOutcome> {
  const deadline = Date.now() + timeoutMs;
  let silences = 0;
  while (silences < SILENT_PROBES) {
    const outcome = await probeVoice(pair);
    if (outcome === "heard") return outcome;
    if (outcome === "silent") silences += 1;
    else if (Date.now() >= deadline) return outcome;
  }
  return "silent";
}
