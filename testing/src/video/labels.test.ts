import assert from "node:assert/strict";
import test from "node:test";
import { VIDEOS } from "./catalog";
import { labelProblems } from "./labels";

for (const video of VIDEOS) {
  if (video.presentation === "teaser") continue;
  await test(`the step labels of ${video.id} are word for word in the wiki`, () => {
    assert.deepEqual(labelProblems(video.labels), []);
  });
}
