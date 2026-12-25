import assert from "node:assert/strict";
import test from "node:test";
import { LIVE_SEGMENT_TIMING } from "./recorder-limits";
import { OPUS_FRAME_MS, opusSample } from "./samples";
import { largestSegmentBytes, smallestSegmentBytes } from "./segment-audio";

const MOST_PROBES_IN_ONE_SEGMENT = 4;

await test("a segment of one probe has room for its container", () => {
  const speech = opusSample("probe").reduce((total, frame) => total + frame.length, 0);

  assert.ok(largestSegmentBytes("probe") > speech);
  assert.ok(smallestSegmentBytes("probe") < speech);
});

await test("three probes cannot pass for one, even when half the frames are lost", () => {
  assert.ok(smallestSegmentBytes("probe", 3) > largestSegmentBytes("probe"));
});

await test("a noise segment is larger than any segment of probes, even when half its frames are lost", () => {
  assert.ok(smallestSegmentBytes("pink-noise") > largestSegmentBytes("probe", MOST_PROBES_IN_ONE_SEGMENT));
});

await test("speech beyond the longest segment is not counted", () => {
  assert.ok(opusSample("pink-noise").length * OPUS_FRAME_MS >= LIVE_SEGMENT_TIMING.longestMs);
  assert.equal(largestSegmentBytes("pink-noise", 2), largestSegmentBytes("pink-noise"));
});
