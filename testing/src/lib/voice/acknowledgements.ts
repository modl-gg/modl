import { readFileSync } from "node:fs";
import { join } from "node:path";
import { REPO_ROOT } from "../paths";

const TEXTS_FILE = join(REPO_ROOT, "backend", "src", "test", "resources", "golden", "acknowledgement-texts.txt");
const LINE = /^([A-Z_]+) (\d+) /;

export interface Acknowledgement {
  readonly kind: string;
  readonly textRevision: number;
}

function readTextRevisions(): ReadonlyMap<string, number> {
  const revisions = new Map<string, number>();
  for (const line of readFileSync(TEXTS_FILE, "utf8").split("\n")) {
    if (line === "") continue;
    const match = LINE.exec(line);
    if (match?.[1] === undefined || match[2] === undefined) throw new Error(`${TEXTS_FILE} has a malformed line: ${line}`);
    revisions.set(match[1], Number(match[2]));
  }
  return revisions;
}

const TEXT_REVISIONS = readTextRevisions();

function acknowledgement(kind: string): Acknowledgement {
  const textRevision = TEXT_REVISIONS.get(kind);
  if (textRevision === undefined) throw new Error(`${TEXTS_FILE} has no ${kind}`);
  return { kind: `PROCESSING_ACKNOWLEDGEMENT_KIND_${kind}`, textRevision };
}

export const VOICE_EVIDENCE_ACKNOWLEDGEMENT = acknowledgement("VOICE_EVIDENCE");
export const REPORT_TRANSCRIPTION_ACKNOWLEDGEMENT = acknowledgement("REPORT_TRANSCRIPTION");
export const LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT = acknowledgement("LIVE_TRANSCRIPTION");
