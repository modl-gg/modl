import { createHash } from "node:crypto";
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, renameSync, rmSync } from "node:fs";
import { createServer, type IncomingMessage, type ServerResponse } from "node:http";
import { join } from "node:path";
import { z } from "zod";
import { errorMessage, readJson, removePath, writeJson, writeText } from "../lib/util";
import type { Shot } from "./capture";
import { ImageComparer } from "./compare";
import { REVIEW_CURRENT, REVIEW_DIFF, REVIEW_FEEDBACK, REVIEW_INCOMING, REVIEW_STATE, SHOTS_BASELINE } from "./paths";
import { REVIEW_PAGE } from "./review-page";
import { shotFile } from "./screens";

const ENTRY_STATUS = z.enum(["changed", "new", "removed"]);
const COMMENT = z.object({ at: z.string(), text: z.string() });
const ENTRY = z.object({
  id: z.string(),
  screen: z.string(),
  variant: z.string(),
  status: ENTRY_STATUS,
  picture: z.string().default(""),
  changedPixels: z.number(),
  ratio: z.number(),
  comments: z.array(COMMENT),
});
const PROBLEM = z.object({ id: z.string(), problems: z.array(z.string()) });
const STATE = z.object({
  generatedAt: z.string(),
  datasetRebuilt: z.boolean(),
  captured: z.number(),
  unchanged: z.number(),
  entries: z.array(ENTRY),
  problems: z.array(PROBLEM),
});

export type ReviewEntry = z.infer<typeof ENTRY>;
export type ReviewState = z.infer<typeof STATE>;

const EMPTY_STATE: ReviewState = { generatedAt: "", datasetRebuilt: false, captured: 0, unchanged: 0, entries: [], problems: [] };
const SHOT_FILE = /^[a-z0-9-]+\.[a-z]+-[a-z]+\.png$/;

export interface ReviewFolders {
  baseline: string;
  incoming: string;
  current: string;
  diff: string;
  state: string;
  feedback: string;
}

export const REVIEW_FOLDERS: ReviewFolders = {
  baseline: SHOTS_BASELINE,
  incoming: REVIEW_INCOMING,
  current: REVIEW_CURRENT,
  diff: REVIEW_DIFF,
  state: REVIEW_STATE,
  feedback: REVIEW_FEEDBACK,
};

export class ReviewConflictError extends Error {}

export function readReviewState(folders: ReviewFolders): ReviewState {
  return readJson(folders.state, STATE, EMPTY_STATE);
}

function writeFeedback(folders: ReviewFolders, state: ReviewState): void {
  const sections = state.entries
    .filter((entry) => entry.comments.length > 0)
    .map((entry) => [`## ${entry.screen} (${entry.variant}, ${entry.status})`, "", ...entry.comments.map((note) => `- ${note.text.replace(/\n+/g, " ")}`), ""].join("\n"));
  writeText(folders.feedback, sections.length === 0 ? "" : `# Design feedback\n\n${sections.join("\n")}`);
}

function saveState(folders: ReviewFolders, state: ReviewState): void {
  writeJson(folders.state, state);
  writeFeedback(folders, state);
}

function pictureHash(file: string): string {
  return createHash("sha256").update(readFileSync(file)).digest("hex");
}

function picturesIn(folder: string): string[] {
  return existsSync(folder) ? readdirSync(folder).filter((file) => SHOT_FILE.test(file)) : [];
}

function splitId(id: string): { screen: string; variant: string } {
  const [screen = id, variant = ""] = id.replace(/\.png$/, "").split(".");
  return { screen, variant };
}

export type ShotResult =
  | { id: string; kind: "failed" }
  | { id: string; kind: "unchanged" }
  | { id: string; kind: "changed" | "new"; picture: string; changedPixels: number; ratio: number };

export interface MergeOptions {
  complete: boolean;
  baseline: readonly string[];
}

export function mergeEntries(previous: readonly ReviewEntry[], results: readonly ShotResult[], options: MergeOptions): ReviewEntry[] {
  const earlier = new Map(previous.map((entry) => [entry.id, entry]));
  const taken = new Map(results.map((result) => [result.id, result]));
  const kept = previous.filter((entry) => {
    const result = taken.get(entry.id);
    return result === undefined ? !options.complete : result.kind === "failed" && entry.status !== "removed";
  });
  const pending = results.flatMap((result): ReviewEntry[] => {
    if (result.kind === "failed" || result.kind === "unchanged") return [];
    const { id, kind, picture, changedPixels, ratio } = result;
    return [{ id, ...splitId(id), status: kind, picture, changedPixels, ratio, comments: earlier.get(id)?.comments ?? [] }];
  });
  const removed = options.complete ? options.baseline.filter((id) => !taken.has(id)) : [];
  return [
    ...kept,
    ...pending,
    ...removed.map((id): ReviewEntry => ({ id, ...splitId(id), status: "removed", picture: "", changedPixels: 0, ratio: 0, comments: earlier.get(id)?.comments ?? [] })),
  ].sort((left, right) => left.id.localeCompare(right.id));
}

export interface ReviewOptions {
  datasetRebuilt: boolean;
  complete: boolean;
}

function idOf(shot: Shot): string {
  return shotFile(shot.screen, shot.variant);
}

function problemId(shot: Shot): string {
  return `${shot.screen}.${shot.variant.id}`;
}

async function compareWithBaseline(folders: ReviewFolders, shots: readonly Shot[]): Promise<ShotResult[]> {
  const comparer = await ImageComparer.open();
  const results: ShotResult[] = [];
  try {
    for (const shot of shots) {
      const id = idOf(shot);
      const incoming = join(folders.incoming, id);
      if (shot.file === "") {
        results.push({ id, kind: "failed" });
        continue;
      }
      rmSync(join(folders.diff, id), { force: true });
      const { changedPixels, ratio } = await comparer.compare(join(folders.baseline, id), incoming, join(folders.diff, id));
      if (changedPixels === 0) results.push({ id, kind: "unchanged" });
      else if (Number.isFinite(changedPixels)) results.push({ id, kind: "changed", picture: pictureHash(incoming), changedPixels, ratio });
      else results.push({ id, kind: "new", picture: pictureHash(incoming), changedPixels: 0, ratio });
    }
  } finally {
    await comparer.close();
  }
  return results;
}

function publishPictures(folders: ReviewFolders, shots: readonly Shot[], options: { complete: boolean }): void {
  mkdirSync(folders.current, { recursive: true });
  for (const shot of shots) {
    if (shot.file !== "") renameSync(join(folders.incoming, idOf(shot)), join(folders.current, idOf(shot)));
  }
  if (!options.complete) return;
  const accounted = new Set(shots.map(idOf));
  for (const folder of [folders.current, folders.diff]) {
    for (const id of picturesIn(folder)) if (!accounted.has(id)) rmSync(join(folder, id), { force: true });
  }
}

export async function buildReview(folders: ReviewFolders, shots: readonly Shot[], options: ReviewOptions): Promise<ReviewState> {
  mkdirSync(folders.diff, { recursive: true });
  const results = await compareWithBaseline(folders, shots);
  publishPictures(folders, shots, options);
  const previous = readReviewState(folders);
  const shotIds = new Set(shots.map(problemId));
  const state: ReviewState = {
    generatedAt: new Date().toISOString(),
    datasetRebuilt: options.datasetRebuilt,
    captured: shots.filter((shot) => shot.file !== "").length,
    unchanged: results.filter((result) => result.kind === "unchanged").length,
    entries: mergeEntries(previous.entries, results, { complete: options.complete, baseline: picturesIn(folders.baseline) }),
    problems: [
      ...(options.complete ? [] : previous.problems.filter((problem) => !shotIds.has(problem.id))),
      ...shots.filter((shot) => shot.problems.length > 0).map((shot) => ({ id: problemId(shot), problems: shot.problems })),
    ],
  };
  saveState(folders, state);
  return state;
}

const SHOWN_PICTURE = z.object({ id: z.string(), picture: z.string() });
export type ShownPicture = z.infer<typeof SHOWN_PICTURE>;

function entryAsShown(state: ReviewState, shown: ShownPicture): ReviewEntry {
  const entry = state.entries.find((candidate) => candidate.id === shown.id);
  if (entry === undefined) throw new ReviewConflictError(`${shown.id} is not waiting for a review any more`);
  if (entry.picture !== shown.picture) throw new ReviewConflictError(`the picture of ${shown.id} changed`);
  return entry;
}

function requireShownPicture(folders: ReviewFolders, entry: ReviewEntry): void {
  if (entry.status === "removed") return;
  const file = join(folders.current, entry.id);
  if (!existsSync(file) || pictureHash(file) !== entry.picture) throw new ReviewConflictError(`the picture of ${entry.id} changed`);
}

export function approve(folders: ReviewFolders, shown: readonly ShownPicture[]): ReviewState {
  const state = readReviewState(folders);
  const entries = shown.map((picture) => entryAsShown(state, picture));
  for (const entry of entries) requireShownPicture(folders, entry);
  mkdirSync(folders.baseline, { recursive: true });
  for (const entry of entries) {
    if (entry.status === "removed") rmSync(join(folders.baseline, entry.id), { force: true });
    else copyFileSync(join(folders.current, entry.id), join(folders.baseline, entry.id));
  }
  const approved = new Set(entries.map((entry) => entry.id));
  const next = { ...state, entries: state.entries.filter((entry) => !approved.has(entry.id)) };
  saveState(folders, next);
  return next;
}

export function acceptAsBaseline(folders: ReviewFolders, shots: readonly Shot[], options: { complete: boolean }): number {
  const accepted = new Set(shots.filter((shot) => shot.file !== "").map(idOf));
  mkdirSync(folders.baseline, { recursive: true });
  for (const id of accepted) {
    copyFileSync(join(folders.incoming, id), join(folders.baseline, id));
    rmSync(join(folders.diff, id), { force: true });
  }
  publishPictures(folders, shots, options);
  if (options.complete) {
    const accounted = new Set(shots.map(idOf));
    for (const id of picturesIn(folders.baseline)) if (!accounted.has(id)) rmSync(join(folders.baseline, id), { force: true });
  }
  const state = readReviewState(folders);
  const shotIds = new Set(shots.map(problemId));
  saveState(folders, {
    ...state,
    entries: options.complete ? [] : state.entries.filter((entry) => !accepted.has(entry.id)),
    problems: options.complete ? [] : state.problems.filter((problem) => !shotIds.has(problem.id)),
  });
  return accepted.size;
}

export function addComment(folders: ReviewFolders, shown: ShownPicture, text: string): ReviewState {
  const state = readReviewState(folders);
  const trimmed = text.trim();
  if (trimmed === "") return state;
  const { id } = entryAsShown(state, shown);
  const next = {
    ...state,
    entries: state.entries.map((entry) => (entry.id === id ? { ...entry, comments: [...entry.comments, { at: new Date().toISOString(), text: trimmed }] } : entry)),
  };
  saveState(folders, next);
  return next;
}

export function emptyIncoming(folders: ReviewFolders): void {
  removePath(folders.incoming);
  mkdirSync(folders.incoming, { recursive: true });
}

const APPROVE_BODY = z.object({ entries: z.array(SHOWN_PICTURE).max(2000) });
const COMMENT_BODY = SHOWN_PICTURE.extend({ text: z.string().max(4000) });
const IMAGE_FOLDER = z.enum(["baseline", "current", "diff"]);
const REVIEW_HEADER = "x-modl-review";
const MAX_BODY_BYTES = 512 * 1024;

async function readBody(request: IncomingMessage): Promise<unknown> {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of request) {
    const buffer = Buffer.isBuffer(chunk) ? chunk : Buffer.from(String(chunk));
    size += buffer.length;
    if (size > MAX_BODY_BYTES) throw new Error("body too large");
    chunks.push(buffer);
  }
  const parsed: unknown = JSON.parse(Buffer.concat(chunks).toString("utf8"));
  return parsed;
}

function send(response: ServerResponse, status: number, type: string, body: string | Buffer): void {
  response.writeHead(status, { "Content-Type": type, "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" });
  response.end(body);
}

function sendJson(response: ServerResponse, value: unknown): void {
  send(response, 200, "application/json", JSON.stringify(value));
}

async function route(folders: ReviewFolders, request: IncomingMessage, response: ServerResponse, allowedHosts: ReadonlySet<string>): Promise<void> {
  if (!allowedHosts.has(request.headers.host ?? "")) {
    send(response, 421, "text/plain", "unknown host");
    return;
  }
  const url = new URL(request.url ?? "/", "http://127.0.0.1");
  if (request.method === "GET") {
    serveGet(folders, url.pathname, response);
    return;
  }
  if (request.method === "POST" && request.headers[REVIEW_HEADER] === "1") {
    if (url.pathname === "/api/approve") {
      sendJson(response, approve(folders, APPROVE_BODY.parse(await readBody(request)).entries));
      return;
    }
    if (url.pathname === "/api/comment") {
      const body = COMMENT_BODY.parse(await readBody(request));
      sendJson(response, addComment(folders, body, body.text));
      return;
    }
  }
  send(response, 404, "text/plain", "not found");
}

function serveGet(folders: ReviewFolders, pathname: string, response: ServerResponse): void {
  if (pathname === "/") {
    send(response, 200, "text/html; charset=utf-8", REVIEW_PAGE);
    return;
  }
  if (pathname === "/api/state") {
    sendJson(response, readReviewState(folders));
    return;
  }
  const [, kind, file = ""] = /^\/files\/([a-z]+)\/([^/]+)$/.exec(pathname) ?? [];
  const folder = IMAGE_FOLDER.safeParse(kind);
  if (!folder.success || !SHOT_FILE.test(file) || !existsSync(join(folders[folder.data], file))) {
    send(response, 404, "text/plain", "not found");
    return;
  }
  send(response, 200, "image/png", readFileSync(join(folders[folder.data], file)));
}

export async function serveReview(folders: ReviewFolders, port: number): Promise<string> {
  if (!Number.isInteger(port) || port < 1024 || port > 65535) throw new Error(`--port must be a port number from 1024 to 65535`);
  const allowedHosts = new Set([`127.0.0.1:${String(port)}`, `localhost:${String(port)}`]);
  const server = createServer((request, response) => {
    route(folders, request, response, allowedHosts)
      .catch((error: unknown) => {
        send(response, error instanceof ReviewConflictError ? 409 : 400, "text/plain", errorMessage(error));
      });
  });
  await new Promise<void>((resolve, reject) => {
    server.once("error", reject);
    server.listen(port, "127.0.0.1", resolve);
  });
  return `http://127.0.0.1:${String(port)}`;
}
