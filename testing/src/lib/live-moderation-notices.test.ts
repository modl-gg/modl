import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import test from "node:test";
import { LiveModerationMessages } from "./contract";
import { REPO_ROOT } from "./paths";

const BACKEND = join(REPO_ROOT, "backend/src/main/java/gg/modl/backend/livemoderation");
const NOTICES = join(BACKEND, "LiveModerationNotices.java");
const LADDER = join(BACKEND, "budget/DegradationLadder.java");
const FETCHER = join(REPO_ROOT, "minecraft/core/src/main/java/gg/modl/minecraft/core/chat/live/LiveRulesFetcher.java");
const FEATURE_SETTINGS = join(REPO_ROOT, "minecraft/core/src/main/java/gg/modl/minecraft/core/feature/FeatureSettingsChannel.java");
const SAMPLE_TIME = "2026-12-24 00:00";

function constant(path: string, name: string): string {
  const match = new RegExp(`\\b${name}\\s*=\\s*"((?:[^"\\\\]|\\\\.)*)";`).exec(readFileSync(path, "utf8"));
  assert.ok(match?.[1] !== undefined, `${path} has no constant ${name}`);
  return match[1];
}

function filled(template: string, values: readonly string[]): string {
  let index = 0;
  const line = template.replace(/\{\}/g, () => {
    const value = values[index];
    index += 1;
    assert.ok(value !== undefined, `${template} has more placeholders than samples`);
    return value;
  });
  assert.equal(index, values.length, `${template} has fewer placeholders than samples`);
  return line;
}

const pool = constant(LADDER, "POOL");
const rendered: readonly (readonly [keyof typeof LiveModerationMessages, string])[] = [
  ["limited", filled(constant(NOTICES, "LIMITED"), [pool, SAMPLE_TIME])],
  ["paused", filled(constant(NOTICES, "PAUSED"), [SAMPLE_TIME])],
  ["dropped", filled(constant(NOTICES, "DROPPED"), ["12"])],
  ["screeningLimited", filled(constant(NOTICES, "SCREENING_LIMITED"), [SAMPLE_TIME])],
  ["ticketLimit", filled(constant(NOTICES, "TICKET_LIMIT"), ["50"])],
  ["demoted", filled(constant(NOTICES, "DEMOTED"), ["Chat Abuse", constant(NOTICES, "LOW_AGREEMENT")])],
  ["demoted", filled(constant(NOTICES, "DEMOTED"), ["Chat Abuse", constant(NOTICES, "TOO_FEW_DECIDED")])],
  ["voiceBehind", constant(NOTICES, "VOICE_BEHIND")],
  ["settingsFailed", constant(FEATURE_SETTINGS, "LIVE_SETTINGS_FAILED")],
  ["rulesFetchFailed", constant(FETCHER, "FETCH_FAILED")],
];

await test("every live moderation console line the product prints matches its harness pattern", () => {
  for (const [key, line] of rendered) {
    assert.match(line, LiveModerationMessages[key], `${key}: ${line}`);
  }
});

await test("every live moderation harness pattern has a rendered product line", () => {
  const covered = new Set<string>(rendered.map(([key]) => key));
  for (const key of Object.keys(LiveModerationMessages)) {
    assert.ok(covered.has(key), `${key} has no rendered product line`);
  }
});
