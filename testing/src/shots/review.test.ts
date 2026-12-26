import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { writeJson } from "../lib/util";
import type { Shot } from "./capture";
import { acceptAsBaseline, addComment, approve, mergeEntries, readReviewState, ReviewConflictError, type ReviewEntry, type ReviewFolders } from "./review";
import { shotFile, VARIANTS, type Variant } from "./screens";

function firstVariant(): Variant {
  const [variant] = VARIANTS;
  if (variant === undefined) throw new Error("the screenshots have no variant");
  return variant;
}

const VARIANT = firstVariant();

const HOME = shotFile("home", VARIANT);
const AUDIT = shotFile("audit", VARIANT);
const NOTE = { at: "2026-06-15T14:00:00.000Z", text: "more space" };

function hashOf(content: string): string {
  return createHash("sha256").update(content).digest("hex");
}

function entry(id: string, content: string, change: Partial<ReviewEntry> = {}): ReviewEntry {
  const [screen = ""] = id.split(".");
  return { id, screen, variant: VARIANT.id, status: "changed", picture: hashOf(content), changedPixels: 5, ratio: 0.1, comments: [], ...change };
}

function shot(screen: string, folders: ReviewFolders, content: string): Shot {
  const file = join(folders.incoming, shotFile(screen, VARIANT));
  writeFileSync(file, content);
  return { screen, variant: VARIANT, file, problems: [] };
}

function withFolders(body: (folders: ReviewFolders) => void): void {
  const root = mkdtempSync(join(tmpdir(), "modl-review-"));
  const folders: ReviewFolders = {
    baseline: join(root, "baseline"),
    incoming: join(root, "incoming"),
    current: join(root, "current"),
    diff: join(root, "diff"),
    state: join(root, "state.json"),
    feedback: join(root, "feedback.md"),
  };
  try {
    for (const folder of [folders.baseline, folders.incoming, folders.current, folders.diff]) mkdirSync(folder);
    body(folders);
  } finally {
    rmSync(root, { recursive: true });
  }
}

function saveEntries(folders: ReviewFolders, entries: readonly ReviewEntry[]): void {
  writeJson(folders.state, { generatedAt: "", datasetRebuilt: false, captured: entries.length, unchanged: 0, entries, problems: [] });
}

function read(folder: string, id: string): string {
  return readFileSync(join(folder, id), "utf8");
}

await test("a screen whose capture failed keeps its picture and its comments, also in a complete run", () => {
  const previous = [entry(HOME, "old", { comments: [NOTE] })];
  for (const complete of [true, false]) {
    assert.deepEqual(mergeEntries(previous, [{ id: HOME, kind: "failed" }], { complete, baseline: [HOME] }), previous);
  }
});

await test("a new picture replaces the entry and keeps the comments", () => {
  const merged = mergeEntries([entry(HOME, "old", { comments: [NOTE] })], [{ id: HOME, kind: "changed", picture: hashOf("next"), changedPixels: 9, ratio: 0.2 }], { complete: false, baseline: [HOME] });
  assert.deepEqual(merged, [entry(HOME, "next", { changedPixels: 9, ratio: 0.2, comments: [NOTE] })]);
});

await test("a screen that looks like the baseline again is not pending", () => {
  assert.deepEqual(mergeEntries([entry(HOME, "old")], [{ id: HOME, kind: "unchanged" }], { complete: false, baseline: [HOME] }), []);
});

await test("a partial run keeps the entries of other screens, a complete run drops them", () => {
  const previous = [entry(AUDIT, "audit"), entry(HOME, "home")];
  const results = [{ id: HOME, kind: "unchanged" } as const];
  assert.deepEqual(mergeEntries(previous, results, { complete: false, baseline: [] }), [entry(AUDIT, "audit")]);
  assert.deepEqual(mergeEntries(previous, results, { complete: true, baseline: [] }), []);
});

await test("a complete run lists a baseline picture without a screen as removed", () => {
  const merged = mergeEntries([], [{ id: HOME, kind: "unchanged" }], { complete: true, baseline: [AUDIT, HOME] });
  assert.deepEqual(merged, [entry(AUDIT, "", { status: "removed", picture: "", changedPixels: 0, ratio: 0 })]);
});

await test("approving the picture on view makes it the baseline", () => {
  withFolders((folders) => {
    writeFileSync(join(folders.baseline, HOME), "old");
    writeFileSync(join(folders.current, HOME), "next");
    saveEntries(folders, [entry(HOME, "next")]);
    assert.deepEqual(approve(folders, [{ id: HOME, picture: hashOf("next") }]).entries, []);
    assert.equal(read(folders.baseline, HOME), "next");
  });
});

await test("approving pictures of which one changed meanwhile approves none", () => {
  withFolders((folders) => {
    writeFileSync(join(folders.baseline, HOME), "old");
    writeFileSync(join(folders.current, HOME), "next");
    writeFileSync(join(folders.current, AUDIT), "newer");
    saveEntries(folders, [entry(AUDIT, "newer", { status: "new" }), entry(HOME, "next")]);
    const stale = [{ id: HOME, picture: hashOf("next") }, { id: AUDIT, picture: hashOf("seen before") }];
    assert.throws(() => approve(folders, stale), ReviewConflictError);
    assert.equal(read(folders.baseline, HOME), "old");
    assert.equal(existsSync(join(folders.baseline, AUDIT)), false);
    assert.equal(readReviewState(folders).entries.length, 2);
  });
});

await test("approving is refused when the file is not the picture of the entry", () => {
  withFolders((folders) => {
    writeFileSync(join(folders.current, HOME), "replaced by a run");
    saveEntries(folders, [entry(HOME, "next")]);
    assert.throws(() => approve(folders, [{ id: HOME, picture: hashOf("next") }]), ReviewConflictError);
    assert.equal(existsSync(join(folders.baseline, HOME)), false);
  });
});

await test("a comment belongs to the picture on view", () => {
  withFolders((folders) => {
    saveEntries(folders, [entry(HOME, "next")]);
    assert.throws(() => addComment(folders, { id: HOME, picture: hashOf("old") }, "too small"), ReviewConflictError);
    addComment(folders, { id: HOME, picture: hashOf("next") }, "too small");
    assert.match(readFileSync(folders.feedback, "utf8"), /too small/);
  });
});

await test("a partial baseline takes only the pictures of this run", () => {
  withFolders((folders) => {
    writeFileSync(join(folders.baseline, AUDIT), "audit baseline");
    writeFileSync(join(folders.current, AUDIT), "audit pending");
    saveEntries(folders, [entry(AUDIT, "audit pending", { comments: [NOTE] }), entry(HOME, "old")]);
    assert.equal(acceptAsBaseline(folders, [shot("home", folders, "home now")], { complete: false }), 1);
    assert.equal(read(folders.baseline, HOME), "home now");
    assert.equal(read(folders.current, HOME), "home now");
    assert.equal(read(folders.baseline, AUDIT), "audit baseline");
    assert.deepEqual(readReviewState(folders).entries, [entry(AUDIT, "audit pending", { comments: [NOTE] })]);
  });
});

await test("a complete baseline drops the pictures of screens that no longer exist", () => {
  withFolders((folders) => {
    writeFileSync(join(folders.baseline, AUDIT), "audit baseline");
    writeFileSync(join(folders.current, AUDIT), "audit pending");
    saveEntries(folders, [entry(AUDIT, "audit pending")]);
    acceptAsBaseline(folders, [shot("home", folders, "home now")], { complete: true });
    assert.equal(existsSync(join(folders.baseline, AUDIT)), false);
    assert.equal(existsSync(join(folders.current, AUDIT)), false);
    assert.deepEqual(readReviewState(folders).entries, []);
  });
});
