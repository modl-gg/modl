import assert from "node:assert/strict";
import test from "node:test";
import { HeardLog } from "../../lib/voice/client";
import { hearsSpeech, probeVoice, voiceSettlesTo, voiceStaysSilent, type ProbedVoice, type VoicePair } from "./voice-probe";

type Route = (deliver: () => void, burst: number) => void;

const delivered: Route = (deliver) => { deliver(); };
const dropped: Route = () => undefined;
const lateBy = (ms: number): Route => (deliver) => { setTimeout(deliver, ms); };
const inTurn = (...routes: readonly Route[]): Route => (deliver, burst) => { routes[Math.min(burst, routes.length - 1)]?.(deliver, burst); };

function voicePair(fromSpeaker: Route, fromListener: Route): VoicePair {
  const heardBySpeaker = new HeardLog();
  const heardByListener = new HeardLog();
  const client = (uuid: string, own: HeardLog, other: HeardLog, route: Route): ProbedVoice => {
    let bursts = 0;
    return {
      uuid,
      speak: async (_sample, frames = 0) => {
        route(() => { other.record(uuid, frames); }, bursts);
        bursts += 1;
        return Promise.resolve(frames);
      },
      heardFrom: (speaker, since) => own.from(speaker, since),
    };
  };
  return {
    speaker: client("speaker", heardBySpeaker, heardByListener, fromSpeaker),
    listener: client("listener", heardByListener, heardBySpeaker, fromListener),
  };
}

await test("speech that arrives is heard, with or without an answer from the listener", async () => {
  assert.equal(await probeVoice(voicePair(delivered, dropped)), "heard");
  assert.equal(await hearsSpeech(voicePair(delivered, dropped)), true);
});

await test("speech that never arrives is silent once later speech over the same link did", async () => {
  assert.equal(await probeVoice(voicePair(dropped, delivered)), "silent");
});

await test("a dead voice link is no silence", async () => {
  assert.equal(await probeVoice(voicePair(dropped, dropped)), "unanswered");
});

await test("speech that arrives shortly after the listener's answer is still heard", async () => {
  assert.equal(await probeVoice(voicePair(lateBy(200), delivered)), "heard");
});

await test("a speaker who falls silent settles after the bursts that still got through", async () => {
  assert.equal(await voiceSettlesTo(voicePair(inTurn(delivered, delivered, dropped), delivered), "silent", 20_000), "silent");
});

await test("a speaker who is never silenced settles to heard when the time is up", async () => {
  assert.equal(await voiceSettlesTo(voicePair(delivered, delivered), "silent", 50), "heard");
});

await test("a speaker who is heard again settles after the bursts that were still dropped", async () => {
  assert.equal(await voiceSettlesTo(voicePair(inTurn(dropped, delivered), delivered), "heard", 20_000), "heard");
});

await test("a speaker who is never heard again is silent over a working link and unanswered over a dead one", async () => {
  assert.equal(await voiceSettlesTo(voicePair(dropped, delivered), "heard", 0), "silent");
  assert.equal(await voiceSettlesTo(voicePair(dropped, dropped), "heard", 0), "unanswered");
});

await test("one burst that gets through ends a silence that had to last", async () => {
  assert.equal(await voiceStaysSilent(voicePair(inTurn(dropped, dropped, delivered), delivered), 20_000), "heard");
});

await test("a silence lasts when every probe is answered, and an unanswered one is asked again", async () => {
  assert.equal(await voiceStaysSilent(voicePair(dropped, delivered), 0), "silent");
  assert.equal(await voiceStaysSilent(voicePair(dropped, inTurn(delivered, dropped, delivered)), 20_000), "silent");
});

await test("a silence nobody can prove is no silence", async () => {
  assert.equal(await voiceStaysSilent(voicePair(dropped, dropped), 0), "unanswered");
});
