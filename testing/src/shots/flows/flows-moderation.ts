import { AiEndpoints } from "../../lib/ai/ai-contract";
import { Endpoints } from "../../lib/contract/contract";
import { jsonArray, jsonField, jsonObject, jsonString } from "../../lib/panel/http";
import { AUTOMOD_SUBJECT, AutomodDecisions, LiveEndpoints } from "../../lib/ai/live-contract";
import { sleep } from "../../lib/util";
import { APPLIED_SUSPECT, DISMISSED_SUSPECT, type AutomodSuspect } from "../automod";
import { withAiModel } from "./flow-ai";
import { eventually, expect, seedPlayer, visible, type Flow, type FlowContext } from "./flow-context";

const AI_ANALYSIS_TIMEOUT_MS = 60_000;
const ANALYSIS_POLL_MS = 500;
const AI_SUGGESTED_PLAYER = seedPlayer("Creeperz");
const AI_MUTED_PLAYER = seedPlayer("FrostByte");
const AI_REPORTER = seedPlayer("LunaBuilds");

async function fileChatReport(context: FlowContext, target: { uuid: string; name: string }, line: string): Promise<string> {
  const created = await context.minecraft("/v1/minecraft/tickets", {
    creatorUuid: AI_REPORTER.uuid,
    creatorName: AI_REPORTER.name,
    type: "chat",
    subject: `Flow: ${target.name} insults players`,
    description: "Insulting people in global chat.",
    reportedPlayerUuid: target.uuid,
    reportedPlayerName: target.name,
    chatMessages: [`${AI_REPORTER.name}: good game everyone`, `${target.name}: ${line}`],
    priority: "normal",
    createdServer: "survival",
  });
  const id = jsonString(created, "id") ?? jsonString(created, "ticketId") ?? jsonString(jsonField(created, "data"), "id");
  if (id === null) throw new Error(`the report answered without an id: ${JSON.stringify(created).slice(0, 200)}`);
  return id;
}

async function analysisOf(context: FlowContext, ticketId: string, ready: (analysis: unknown) => boolean): Promise<unknown> {
  const deadline = Date.now() + AI_ANALYSIS_TIMEOUT_MS;
  while (Date.now() < deadline) {
    const analysis = jsonField((await context.api(Endpoints.ticket(ticketId))).json, "aiAnalysis");
    if (ready(analysis)) return analysis;
    await sleep(ANALYSIS_POLL_MS);
  }
  throw new Error(`ticket ${ticketId} received no AI analysis`);
}

export const APPLY_AI_SUGGESTION: Flow = {
  name: "apply an AI suggestion from a chat report",
  async run(context) {
    const line = "you are all useless trash players";
    await withAiModel(context, "stub-low", false, async () => {
      const ticketId = await fileChatReport(context, AI_SUGGESTED_PLAYER, line);
      await analysisOf(context, ticketId, (analysis) => jsonObject(analysis, "suggestedAction") !== null);
      const before = await context.playerText(AI_SUGGESTED_PLAYER.uuid);
      const page = await context.page(true);
      await context.openTicket(page, ticketId);
      await visible(page.getByTestId("ai-quote").filter({ hasText: line }));
      await page.getByRole("button", { name: context.t("ticket.ai.apply"), exact: true }).click();
      await visible(page.locator("li", { hasText: context.t("ticket.aiApplied") }));
      await eventually(async () => (await context.playerText(AI_SUGGESTED_PLAYER.uuid)).length > before.length, "the suggested punishment was not added to the reported player");
      const applied = jsonField((await context.api(Endpoints.ticket(ticketId))).json, "aiAnalysis");
      expect(jsonString(applied, "appliedBy") !== null, "the analysis does not record who applied it");
      await visible(page.getByText(context.t("ticket.ai.appliedByStaff")));
    });
  },
};

export const CONFIRM_AUTOMATED_MUTE: Flow = {
  name: "confirm an automated mute from the player window",
  async run(context) {
    await withAiModel(context, "stub-violation", true, async () => {
      const ticketId = await fileChatReport(context, AI_MUTED_PLAYER, "nobody wants you here, quit the server");
      const analysis = await analysisOf(context, ticketId, (candidate) => jsonField(candidate, "wasAppliedAutomatically") === true);
      const punishmentId = jsonString(analysis, "punishmentId");
      if (punishmentId === null) throw new Error("the automated analysis names no punishment");
      const awaiting = async () => jsonField((await context.api(AiEndpoints.punishment(punishmentId))).json, "awaitingConfirmation") === true;
      expect(await awaiting(), "the automated mute does not await confirmation");
      const page = await context.page(true);
      const window = await context.openPlayerWindow(page, AI_MUTED_PLAYER);
      await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
      const entry = window.locator("div.rounded-lg.border", { hasText: punishmentId }).first();
      await entry.getByRole("button", { name: context.t("common.showMore") }).click();
      await entry.getByRole("button", { name: context.t("ticket.ai.confirm"), exact: true }).click();
      await visible(page.locator("li", { hasText: context.t("ticket.aiConfirmed") }));
      await eventually(async () => jsonField((await context.api(AiEndpoints.punishment(punishmentId))).json, "automatedConfirmed") === true, "the automated mute is not confirmed");
      expect(!(await awaiting()), "the confirmed mute still awaits confirmation");
      await entry.getByRole("button", { name: context.t("ticket.ai.confirm"), exact: true }).waitFor({ state: "detached" });
    });
  },
};

async function decideAutomodEpisode(context: FlowContext, player: AutomodSuspect, button: string, decision: string, label: string): Promise<unknown> {
  const ticketId = await context.ticketIdWithSubject(AUTOMOD_SUBJECT(player.name));
  const page = await context.page(true);
  await context.openTicket(page, ticketId);
  const episode = page.getByTestId("automod-episode").first();
  await visible(episode.getByText(player.line));
  await episode.getByRole("button", { name: context.t(button), exact: true }).click();
  const recorded = async () => jsonArray((await context.api(LiveEndpoints.episodes(ticketId))).json, "episodes")[0];
  await eventually(async () => jsonString(await recorded(), "decision") === decision, `the episode of ${player.name} was not decided`);
  await visible(episode.getByText(context.t(label)));
  await episode.getByRole("button", { name: context.t(button), exact: true }).waitFor({ state: "detached" });
  return recorded();
}

export const DECIDE_AUTOMOD_EPISODES: Flow = {
  name: "apply one automod episode and dismiss another",
  async run(context) {
    const applied = await decideAutomodEpisode(context, APPLIED_SUSPECT, "ticket.automod.apply", AutomodDecisions.agreed, "ticket.automod.agreed");
    const punishmentId = jsonString(applied, "punishmentId");
    expect(punishmentId !== null && (await context.playerText(APPLIED_SUSPECT.uuid)).includes(punishmentId), "the applied episode punished nobody");
    const dismissed = await decideAutomodEpisode(context, DISMISSED_SUSPECT, "ticket.automod.dismiss", AutomodDecisions.disagreed, "ticket.automod.disagreed");
    expect(jsonString(dismissed, "punishmentId") === null, "the dismissed episode names a punishment");
  },
};
