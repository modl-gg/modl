import assert from "node:assert/strict";
import test from "node:test";
import { playFrames, speakFrames, type VoiceClient } from "./client";
import { OPUS_FRAME_MS, opusSample } from "./samples";

const STOP_AFTER = 3;

function talker(onFrame: (sent: number) => void): Pick<VoiceClient, "speak"> & { sent: number } {
  const client = {
    sent: 0,
    speak: async (...[sample, maxFrames, signal]: Parameters<VoiceClient["speak"]>) => playFrames(sample, maxFrames, () => {
      client.sent += 1;
      onFrame(client.sent);
    }, signal),
  };
  return client;
}

await test("a play that is stopped sends no further frame and reports the frames it sent", async () => {
  const stopped = new AbortController();
  const sequences: bigint[] = [];
  const started = Date.now();
  const sent = await playFrames("probe", undefined, (_frame, sequence) => {
    sequences.push(sequence);
    if (sequences.length === STOP_AFTER) stopped.abort();
  }, stopped.signal);
  assert.equal(sent, STOP_AFTER);
  assert.deepEqual(sequences, [0n, 1n, 2n]);
  assert.ok(Date.now() - started < opusSample("probe").length * OPUS_FRAME_MS);
});

await test("a play without a signal sends the frames it was asked for", async () => {
  let frames = 0;
  assert.equal(await playFrames("probe", STOP_AFTER, () => { frames += 1; }), STOP_AFTER);
  assert.equal(frames, STOP_AFTER);
});

await test("speech longer than its sample repeats the sample until every frame is said", async () => {
  const frames = opusSample("probe").length + STOP_AFTER;
  const voice = talker(() => undefined);
  assert.equal(await speakFrames(voice, "probe", frames), frames);
  assert.equal(voice.sent, frames);
});

await test("stopped speech ends instead of repeating the sample forever", async () => {
  const stopped = new AbortController();
  const voice = talker((sent) => {
    if (sent === STOP_AFTER) stopped.abort();
  });
  assert.equal(await speakFrames(voice, "probe", 10_000, stopped.signal), STOP_AFTER);
  assert.equal(voice.sent, STOP_AFTER);
});

await test("speech that was stopped before it began says nothing", async () => {
  const voice = talker(() => undefined);
  assert.equal(await speakFrames(voice, "probe", STOP_AFTER, AbortSignal.abort()), 0);
  assert.equal(voice.sent, 0);
});
