import assert from "node:assert/strict";
import test from "node:test";
import { largestStoredFrameBytes, speakerWindowBytes, speechThatOverfills, type OverfillRequest } from "./crowd-speech";
import { VOICE_BUFFER_LIMITS } from "./recorder-limits";

function frames(count: number, bytes: number): Buffer[] {
  return Array.from({ length: count }, () => Buffer.alloc(bytes));
}

function request(sample: readonly Buffer[]): OverfillRequest {
  return { sample, speakers: 4, shareMb: 1, windowSeconds: 300, overfill: 1.5 };
}

await test("the speech is the shortest that overfills the share by the wanted factor", () => {
  const speech = speechThatOverfills(request(frames(3, 256)));

  assert.equal(speech.framesPerSpeaker, 1536);
  assert.equal(speech.seconds, 30.72);
  assert.equal(speech.speechMegabytes, 1.5);
});

await test("a stored frame counts its header and the larger of the plain and the encrypted form", () => {
  assert.equal(largestStoredFrameBytes([Buffer.alloc(40), Buffer.alloc(280)]), VOICE_BUFFER_LIMITS.frameHeaderBytes + 16 + 288);
});

await test("speech over what one speaker may keep in the window is refused, because that limit would drop it", () => {
  assert.throws(() => speechThatOverfills({ ...request(frames(3, 1000)), speakers: 1, windowSeconds: 60 }),
    /each speaker would store 1628055 bytes, over the 983040 one speaker may keep in the 60 second window/);
});

await test("a short burst above the average rate of the limit is allowed, because the limit counts the whole window", () => {
  const speech = speechThatOverfills(request(frames(3, 304)));

  assert.ok(speech.storedBytesPerSpeaker / speech.seconds > VOICE_BUFFER_LIMITS.speakerBytesPerSecond);
  assert.ok(speech.storedBytesPerSpeaker <= speakerWindowBytes(300));
});

await test("speech longer than the window is refused, because it would expire instead of overflowing", () => {
  assert.throws(() => speechThatOverfills({ ...request(frames(3, 50)), windowSeconds: 60 }), /longer than the 60 second window/);
});

await test("a sample without frames is refused", () => {
  assert.throws(() => speechThatOverfills(request([])), /without frames/);
});
