import assert from "node:assert/strict";
import test from "node:test";
import { speakerWindowBytes, speechThatOverfills } from "../../lib/voice/crowd-speech";
import { VOICE_BUFFER_LIMITS } from "../../lib/voice/recorder-limits";
import { opusSample } from "../../lib/voice/samples";
import { BUDGET_CROWD } from "./voice-budget-crowd";

const LONGEST_SPEECH_SECONDS = 75;

await test("the budget scenario overfills the smallest share in time and under the limit per speaker", () => {
  const speech = speechThatOverfills({ ...BUDGET_CROWD, sample: opusSample(BUDGET_CROWD.sample) });

  assert.ok(speech.speechMegabytes >= VOICE_BUFFER_LIMITS.smallestShareMb * BUDGET_CROWD.overfill, JSON.stringify(speech));
  assert.ok(speech.storedBytesPerSpeaker <= speakerWindowBytes(BUDGET_CROWD.windowSeconds), JSON.stringify(speech));
  assert.ok(speech.seconds <= LONGEST_SPEECH_SECONDS, JSON.stringify(speech));
});
