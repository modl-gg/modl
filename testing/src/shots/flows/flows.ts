import { join } from "node:path";
import { throwIfCancelled } from "../../lib/cancellation";
import type { Logger } from "../../lib/log";
import { errorMessage, writeJson, writeText } from "../../lib/util";
import { ShotBrowser } from "../capture";
import { FlowContext, type Flow, type FlowPanel } from "./flow-context";
import { flowReport, type FlowResult, type FlowRun } from "./flow-panels";
import {
  PLAYER_REPLAYS_RETRY, REPLAY_LABELS, REPLAY_LABELS_NOT_LOADED, REPLAY_SHARE, SHARE_DIALOG_NOT_LOADED, VOICE_EVIDENCE, VOICE_LABEL, VOICE_SHARE, VOICE_TRANSCRIBE_ACTION, VOICE_TRANSCRIPT_RETRY,
} from "./flows-media";
import { APPLY_AI_SUGGESTION, CONFIRM_AUTOMATED_MUTE, DECIDE_AUTOMOD_EPISODES } from "./flows-moderation";
import {
  PLAYER_TICKETS_RETRY, PLAYER_WINDOW, PUNISH, PUNISH_DURING_UPLOAD, PUNISH_WITH_A_RENAMED_TYPE, PUNISH_WITHOUT_REASON, PUNISHMENT_LOOKUP, VOICE_EXEMPTION_OF_TWO_WINDOWS, VOICE_EXPORT_KEEPS_ITS_DIALOG,
} from "./flows-player";
import { APPEAL, APPEAL_CODE_STEP, APPEAL_FORM_STARTS_OVER, ARTICLE_IMAGE, HOMEPAGE_OFF, PARDON_APPEAL, PUBLIC_PAGES_ON_A_PHONE, PUBLIC_TICKET_RECOVERS, WEB_TICKET_NAME } from "./flows-public";
import {
  DEFAULT_LANGUAGE, DRAFT_ACROSS_LAYOUTS, EDITOR_KEEPS_TYPED_TEXT, KEYBOARD_FOCUS, LENGTH_EDITED_IN_ITS_CELL, ROLE_CREATED_AND_EDITED, MAIL_REFUSED, PASSKEY_ASKS_AFTER_SAVE, PASSWORD_SIGN_IN_NEEDS_OWNER_PASSWORD, SERVER_ROLLOUT, SESSION_LIST_RETRY, SETTINGS_EDITS, SETTINGS_ON_A_TABLET, settingsFlow, SOURCE_LINK_IN_SETTINGS, STORAGE_DRAFT_SURVIVES_A_FAILED_REFRESH, TRANSCRIPTION_TRAINING_PROVIDER, VOICE_REPORTS_SETTINGS,
} from "./flows-settings";
import { AUDIT_LOG, INVITE, MANAGE_LOWER_MEMBERS, ROLLBACK_FROM_STAFF_DETAILS, SIGN_IN } from "./flows-staff";
import { ACCEPT_REPORT, LINKED_TICKETS, REPLY_SURVIVES_THE_FIRST_STAFF_RECORD, TICKET_ACCESSIBLE_NAMES, TICKET_LIST_RETURN, TICKET_REPLY } from "./flows-tickets";

export type { Flow } from "./flow-context";

const REPORTED_CLUES = 5;

const FLOWS: readonly Flow[] = [
  SIGN_IN,
  PLAYER_WINDOW,
  PUNISH,
  PUNISH_WITHOUT_REASON,
  PUNISH_DURING_UPLOAD,
  PUNISH_WITH_A_RENAMED_TYPE,
  PUNISHMENT_LOOKUP,
  VOICE_EXEMPTION_OF_TWO_WINDOWS,
  VOICE_EXPORT_KEEPS_ITS_DIALOG,
  PLAYER_TICKETS_RETRY,
  PLAYER_REPLAYS_RETRY,
  TICKET_REPLY,
  REPLY_SURVIVES_THE_FIRST_STAFF_RECORD,
  TICKET_ACCESSIBLE_NAMES,
  TICKET_LIST_RETURN,
  LINKED_TICKETS,
  VOICE_EVIDENCE,
  VOICE_TRANSCRIPT_RETRY,
  VOICE_LABEL,
  VOICE_SHARE,
  SHARE_DIALOG_NOT_LOADED,
  REPLAY_SHARE,
  REPLAY_LABELS,
  REPLAY_LABELS_NOT_LOADED,
  ACCEPT_REPORT,
  APPLY_AI_SUGGESTION,
  CONFIRM_AUTOMATED_MUTE,
  DECIDE_AUTOMOD_EPISODES,
  APPEAL,
  PARDON_APPEAL,
  APPEAL_FORM_STARTS_OVER,
  APPEAL_CODE_STEP,
  PUBLIC_TICKET_RECOVERS,
  WEB_TICKET_NAME,
  PUBLIC_PAGES_ON_A_PHONE,
  INVITE,
  MANAGE_LOWER_MEMBERS,
  ROLLBACK_FROM_STAFF_DETAILS,
  AUDIT_LOG,
  MAIL_REFUSED,
  DRAFT_ACROSS_LAYOUTS,
  SOURCE_LINK_IN_SETTINGS,
  SETTINGS_ON_A_TABLET,
  PASSWORD_SIGN_IN_NEEDS_OWNER_PASSWORD,
  PASSKEY_ASKS_AFTER_SAVE,
  SESSION_LIST_RETRY,
  SERVER_ROLLOUT,
  EDITOR_KEEPS_TYPED_TEXT,
  LENGTH_EDITED_IN_ITS_CELL,
  ROLE_CREATED_AND_EDITED,
  STORAGE_DRAFT_SURVIVES_A_FAILED_REFRESH,
  DEFAULT_LANGUAGE,
  ARTICLE_IMAGE,
  HOMEPAGE_OFF,
  KEYBOARD_FOCUS,
  TRANSCRIPTION_TRAINING_PROVIDER,
  VOICE_REPORTS_SETTINGS,
  VOICE_TRANSCRIBE_ACTION,
  ...SETTINGS_EDITS.map(settingsFlow),
];

export function selectedFlows(only: string | null): readonly Flow[] {
  const selected = FLOWS.filter((flow) => only === null || flow.name.includes(only));
  if (selected.length === 0) throw new Error(`no flow name contains "${only ?? ""}"`);
  return selected;
}

function fileSafe(name: string): string {
  return name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 60);
}

export interface FlowOutput {
  readonly outDir: string;
  readonly logger: Logger;
}

function lastClues(kind: string, clues: readonly string[]): string {
  return clues.length === 0 ? "" : `; ${kind}: ${clues.slice(-REPORTED_CLUES).join(", ")}`;
}

function failureReason(error: unknown, context: FlowContext): string {
  const clues = [lastClues("refused requests", context.refused), lastClues("dropped requests", context.dropped), lastClues("script errors", context.scriptErrors)];
  return `${errorMessage(error).split("\n")[0] ?? ""}${clues.join("")}`;
}

async function runFlow(flow: Flow, panel: FlowPanel, browser: ShotBrowser, output: FlowOutput): Promise<FlowResult> {
  const context = new FlowContext(panel, browser);
  const started = Date.now();
  const ended = () => ({ name: flow.name, panel: panel.backend.name, seconds: Math.round((Date.now() - started) / 1000) });
  try {
    await panel.backend.skipRateLimitWindow();
    await flow.run(context);
    output.logger.info(`passed: ${flow.name}`);
    return { ...ended(), ok: true };
  } catch (error) {
    const reason = failureReason(error, context);
    output.logger.warn(`FAILED: ${flow.name}: ${reason}`);
    const page = context.pages.at(-1);
    const screenshot = join(output.outDir, `${fileSafe(flow.name)}.${panel.backend.name}.png`);
    const pictured = await page?.screenshot({ path: screenshot }).then(() => true, () => false) ?? false;
    return { ...ended(), ok: false, error: reason, ...(pictured ? { screenshot } : {}) };
  } finally {
    await context.close();
  }
}

export async function runWaitingFlows(waiting: Flow[], panel: FlowPanel, output: FlowOutput, results: FlowResult[]): Promise<void> {
  const browser = await ShotBrowser.open(panel.backend);
  try {
    for (let flow = waiting.shift(); flow !== undefined; flow = waiting.shift()) {
      results.push(await runFlow(flow, panel, browser, output));
      throwIfCancelled();
    }
  } finally {
    await browser.close();
  }
}

export function writeFlowReport(run: FlowRun, outDir: string): void {
  writeJson(join(outDir, "flows.json"), run);
  writeText(join(outDir, "flows.md"), flowReport(run, (path) => path.slice(outDir.length + 1)));
}
