import type { Locator, Page } from "playwright-core";
import { z } from "zod";
import { Endpoints } from "../../lib/contract/contract";
import { jsonArray, jsonField, jsonObject, jsonString } from "../../lib/panel/http";
import { MOBILE } from "../capture";
import { banToAppeal, editHomepageSettings, expectOk, expectTicketClosed, MANUAL_BAN_ORDINAL, punishmentType } from "./flow-api";
import {
  attachFile, delayRequests, eventually, expect, failRequests, failRequestsLater, occurrences, ONE_PIXEL_PNG, requestDuring, responseDuring, saveSettings, seedPlayer, visible, type Flow, type FlowContext,
} from "./flow-context";
import { findInJson } from "../json";

const APPEALING_PLAYER = seedPlayer("TNTnoob");
const PARDONED_PLAYER = seedPlayer("OakLeaf");
const DROPDOWN_PLAYER = seedPlayer("MossyCobble");
const INTERRUPTED_PLAYER = seedPlayer("EmeraldEli");
const PHONE_PLAYER = seedPlayer("RedstoneRex");
const APPEAL_TEXT = "Flow: I was banned by mistake.";
const LONGEST_FOOTER_LABEL = "D".repeat(48);
const FOOTER_LINKS_KEPT = 7;
const JSON_LIST = z.array(z.unknown()).catch([]);
const PHONE_LAYOUT_PROBLEM = `(() => {
  const page = document.documentElement;
  if (page.scrollWidth > window.innerWidth) return "the page is " + page.scrollWidth + " px wide in a " + window.innerWidth + " px viewport";
  for (const message of document.querySelectorAll('[data-modl="message"]')) {
    const edge = message.getBoundingClientRect().right + 1;
    for (const part of message.querySelectorAll("*")) {
      if (part.getBoundingClientRect().right > edge) return "a message part runs past the message edge: " + (part.textContent || "").trim().slice(0, 60);
    }
  }
  return "";
})()`;

async function lookUpPunishment(context: FlowContext, visitor: Page, punishmentId: string): Promise<void> {
  await visitor.getByRole("textbox", { name: context.t("appeals.punishmentId") }).fill(punishmentId);
  await visitor.getByRole("button", { name: context.t("appeals.checkStatus") }).click();
}

async function appealPublicly(context: FlowContext, visitor: Page, punishmentId: string): Promise<string> {
  await context.open(visitor, "/appeal");
  await lookUpPunishment(context, visitor, punishmentId);
  await visitor.locator("textarea").first().fill(APPEAL_TEXT);
  await visitor.getByRole("button", { name: context.t("appeals.submitAppeal") }).click();
  await visitor.waitForURL((url) => url.pathname.startsWith("/ticket/"));
  const appealPath = new URL(visitor.url()).pathname;
  return decodeURIComponent(appealPath.slice("/ticket/".length));
}

async function expectFormattedAppealConversation(context: FlowContext, visitor: Page, punishmentId: string, appealId: string): Promise<void> {
  await context.open(visitor, "/appeal");
  await lookUpPunishment(context, visitor, punishmentId.toLowerCase());
  await visitor.getByRole("link", { name: context.t("appeals.openAppeal"), exact: true }).click();
  await visitor.waitForURL((url) => url.pathname === `/ticket/${encodeURIComponent(appealId)}`);
  const firstMessage = visitor.locator('[data-modl="message"]').first();
  await visible(firstMessage.getByText(APPEAL_TEXT));
  const shown = await firstMessage.innerText();
  expect(!shown.includes("**"), `the appeal conversation shows raw markdown: ${shown.slice(0, 200)}`);
}

function replyBox(context: FlowContext, visitor: Page): Locator {
  return visitor.getByRole("textbox", { name: context.t("playerTicket.replyLabel") });
}

function sendReplyButton(context: FlowContext, visitor: Page): Locator {
  return visitor.getByRole("button", { name: context.t("playerTicket.sendReply") });
}

async function replyWithFileOnAppealTicket(context: FlowContext, visitor: Page, appealId: string): Promise<void> {
  const reply = "Flow: here is my proof.";
  const attachment = "flow-proof.txt";
  await attachFile(visitor.getByRole("button", { name: context.t("upload.attachFiles") }), { name: attachment, mimeType: "text/plain", buffer: Buffer.from("proof\n") });
  await visible(visitor.getByText(attachment));
  await replyBox(context, visitor).fill(reply);
  await sendReplyButton(context, visitor).click();
  await eventually(async () => {
    const text = (await context.api(Endpoints.ticket(appealId))).text;
    return text.includes(reply) && text.includes(attachment);
  }, "the player's reply with its attachment is not on the appeal");
}

export const APPEAL: Flow = {
  name: "appeal a ban publicly and answer it as staff",
  async run(context) {
    const punishmentId = await banToAppeal(context, APPEALING_PLAYER.uuid, "Flow: ban to appeal");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    await replyWithFileOnAppealTicket(context, visitor, appealId);
    const staff = await context.page(true);
    await context.openTicket(staff, appealId);
    const answer = "Flow: we reviewed the appeal.";
    await staff.getByRole("textbox", { name: context.t("ticket.replyLabel") }).fill(answer);
    await staff.getByRole("button", { name: context.t("ticket.send") }).click();
    await eventually(async () => (await context.api(Endpoints.ticket(appealId))).text.includes(answer), "the staff answer is not on the appeal");
    await visitor.reload();
    await visible(visitor.getByText(answer));
    await expectFormattedAppealConversation(context, visitor, punishmentId, appealId);
  },
};

export const PARDON_APPEAL: Flow = {
  name: "pardon an appeal from the ticket with one request",
  async run(context) {
    const pardonMessage = "we have decided to remove the punishment completely";
    const punishmentId = await banToAppeal(context, PARDONED_PLAYER.uuid, "Flow: ban to pardon on appeal");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    const staff = await context.page(true);
    await context.openTicket(staff, appealId);
    await staff.getByRole("combobox", { name: context.t("ticket.replyAction") }).click();
    await staff.getByRole("option", { name: "Pardon", exact: true }).click();
    await staff.getByRole("button", { name: context.t("ticket.send") }).click();
    const appeal = await expectTicketClosed(context, appealId, "the appeal was not closed by the pardon");
    expect(occurrences(appeal, pardonMessage) === 1, `the appeal holds the pardon reply ${String(occurrences(appeal, pardonMessage))} times`);
    const player = await context.playerText(PARDONED_PLAYER.uuid);
    expect(occurrences(player, "APPEAL_ACCEPT") === 1, `the ban holds ${String(occurrences(player, "APPEAL_ACCEPT"))} appeal approvals`);
    await visitor.reload();
    await visible(visitor.getByText(pardonMessage));
  },
};

export const APPEAL_FORM_STARTS_OVER: Flow = {
  name: "checking a punishment again starts its appeal form over",
  async run(context) {
    const question = "Which rule was it?";
    const answer = "Cheating";
    const type = Endpoints.punishmentType(MANUAL_BAN_ORDINAL);
    const appealForm = jsonObject(await punishmentType(context, MANUAL_BAN_ORDINAL), "appealForm");
    const [section] = jsonArray(appealForm, "sections");
    const sectionId = jsonString(section, "id");
    if (appealForm === null || sectionId === null) throw new Error("Manual Ban has no appeal form with a section");
    const dropdown = { id: "flow_rule", type: "dropdown", label: question, required: false, order: 99, sectionId, options: ["Chat", answer] };
    const punishmentId = await banToAppeal(context, DROPDOWN_PLAYER.uuid, "Flow: ban with a question");
    try {
      await expectOk(context, "PATCH", type, { appealForm: { ...appealForm, fields: [...jsonArray(appealForm, "fields"), dropdown] } });
      const visitor = await context.page(false);
      await context.open(visitor, "/appeal");
      await lookUpPunishment(context, visitor, punishmentId);
      const choice = visitor.getByRole("combobox", { name: question });
      await choice.click();
      await visitor.getByRole("option", { name: answer, exact: true }).click();
      await visible(choice.getByText(answer, { exact: true }));
      await visitor.getByRole("button", { name: context.t("appeals.checkStatus") }).click();
      await visible(choice.getByText(context.t("appeals.selectAnOption"), { exact: true }));
    } finally {
      await expectOk(context, "PATCH", type, { appealForm });
    }
  },
};

export const PUBLIC_TICKET_RECOVERS: Flow = {
  name: "a public ticket keeps the typed reply through failed requests",
  async run(context) {
    const punishmentId = await banToAppeal(context, INTERRUPTED_PLAYER.uuid, "Flow: ban on a bad connection");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    const ticket = `/v1/public/tickets/${encodeURIComponent(appealId)}`;
    const replies = `${ticket}/replies`;
    const restoreTicket = await failRequests(visitor, ticket, 503);
    await visitor.reload();
    const retry = visitor.getByRole("alert").getByRole("button", { name: context.t("common.retry"), exact: true });
    await visible(retry);
    expect((await visitor.getByText(context.t("playerTicket.notFound"), { exact: true }).count()) === 0, "a failed request is shown as a missing ticket");
    await restoreTicket();
    await retry.click();
    const reply = replyBox(context, visitor);
    const send = sendReplyButton(context, visitor);
    await reply.fill("Flow: first line");
    const failReply = await failRequestsLater(visitor, replies, 503);
    await requestDuring(visitor, replies, async () => send.click());
    await reply.pressSequentially(", typed while sending");
    failReply();
    await visible(visitor.getByText(context.t("playerTicket.replyFailed"), { exact: true }));
    const kept = "Flow: first line, typed while sending";
    expect((await reply.inputValue()) === kept, `the reply reads "${await reply.inputValue()}" after a failed send`);
    const deliverReply = await delayRequests(visitor, replies);
    await requestDuring(visitor, replies, async () => send.click());
    await reply.pressSequentially(", and more");
    await failRequests(visitor, ticket, 503);
    await responseDuring(visitor, ticket, async () => {
      deliverReply();
      await eventually(async () => (await context.api(Endpoints.ticket(appealId))).text.includes(kept), "the second send did not reach the ticket");
    });
    await eventually(async () => send.isEnabled(), "Send stays disabled after the reply was sent");
    expect((await reply.inputValue()) === `${kept}, and more`, `the reply reads "${await reply.inputValue()}" after the ticket could not be loaded again`);
    await visible(visitor.locator('[data-modl="message"]', { hasText: APPEAL_TEXT }));
  },
};

async function expectFitsPhone(page: Page, where: string): Promise<void> {
  const problem: unknown = await page.evaluate(PHONE_LAYOUT_PROBLEM);
  expect(problem === "", `${where} does not fit a phone: ${typeof problem === "string" ? problem : "the layout check did not answer"}`);
}

async function addLongestFooterLink(context: FlowContext): Promise<void> {
  await editHomepageSettings(context, (settings) => {
    const kept = JSON_LIST.parse(settings["footerLinks"]).slice(0, FOOTER_LINKS_KEPT);
    return { ...settings, footerLinks: [...kept, { label: LONGEST_FOOTER_LABEL, url: "https://example.com/flow", kind: "HOMEPAGE_FOOTER_LINK_KIND_OTHER" }] };
  });
}

export const PUBLIC_PAGES_ON_A_PHONE: Flow = {
  name: "public pages: a long footer label and a closed appeal fit a phone screen",
  async run(context) {
    await addLongestFooterLink(context);
    const punishmentId = await banToAppeal(context, PHONE_PLAYER.uuid, "Flow: ban to reject on appeal");
    const visitor = await context.page(false);
    const appealId = await appealPublicly(context, visitor, punishmentId);
    await expectOk(context, "POST", `${Endpoints.panelPlayer(PHONE_PLAYER.uuid)}/punishments/${encodeURIComponent(punishmentId)}/modifications`, { type: "APPEAL_REJECT", appealTicketId: appealId });
    await visitor.setViewportSize(MOBILE);
    await visitor.reload();
    await visible(visitor.locator('[data-modl="message"][data-modl-sender="system"]'));
    await expectFitsPhone(visitor, "the closed appeal");
    await context.open(visitor, "/");
    await visible(visitor.locator('[data-modl="footer-link"]', { hasText: LONGEST_FOOTER_LABEL }));
    await expectFitsPhone(visitor, "the homepage with a 48 character footer label");
  },
};

export const ARTICLE_IMAGE: Flow = {
  name: "settings/knowledgebase: an image uploaded into a new article shows on its public page",
  async run(context) {
    const title = "Flow: spawn map";
    const image = "flow-spawn.png";
    const page = await context.page(true);
    await context.open(page, "/panel/settings/knowledgebase");
    await page.getByRole("button", { name: context.t("settings.knowledgebase.addArticle"), exact: true }).first().click();
    const dialog = page.getByRole("dialog", { name: context.t("settings.knowledgebase.addArticle") });
    await dialog.getByRole("textbox", { name: context.t("settings.knowledgebase.articleTitle"), exact: true }).fill(title);
    const content = dialog.getByRole("textbox", { name: context.t("markdown.editorLabel"), exact: true });
    await content.fill("The spawn map:");
    await visible(dialog.getByRole("button", { name: context.t("markdown.formattingHelp"), exact: true }));
    await attachFile(dialog.getByRole("button", { name: context.t("upload.attachFiles"), exact: true }), { name: image, mimeType: "image/png", buffer: ONE_PIXEL_PNG });
    await eventually(async () => (await content.inputValue()).startsWith(`The spawn map:\n\n![${image}](`), "the uploaded image was not added to the article text");
    await dialog.getByRole("button", { name: context.t("common.save"), exact: true }).click();
    await dialog.waitFor({ state: "hidden" });
    const article = findInJson((await context.api("/v1/panel/knowledgebase/categories")).json, (candidate) => jsonString(candidate, "title") === title);
    const slug = jsonString(article, "slug");
    if (slug === null) throw new Error("the new article is not in the knowledgebase");
    const visitor = await context.page(false);
    await context.open(visitor, `/article/${encodeURIComponent(slug)}`);
    await visible(visitor.locator(`[data-modl="article-body"] img[alt="${image}"]`));
    await eventually(async () => (await visitor.title()).startsWith(`${title} - `), "the browser title does not name the article");
  },
};

export const HOMEPAGE_OFF: Flow = {
  name: "settings/homepage: with the homepage off the root opens the panel and the knowledgebase stays public",
  async run(context) {
    const owner = await context.page(true);
    await context.open(owner, "/panel/settings/homepage");
    const shown = owner.getByRole("switch", { name: context.t("settings.homepage.enabled"), exact: true });
    await shown.waitFor();
    expect((await shown.getAttribute("aria-checked")) === "true", "the homepage is not shown on the seeded panel");
    const cards = async (): Promise<string> => JSON.stringify(jsonField((await context.api("/v1/panel/settings/homepage")).json, "cards"));
    const cardsBefore = await cards();
    try {
      await shown.click();
      await saveSettings(owner, context);
      await owner.getByRole("button", { name: context.t("settings.homepage.openHomepage"), exact: true }).waitFor({ state: "hidden" });
      const audit = await context.api("/v1/panel/logs?limit=20");
      expect(audit.text.includes("Changed the homepage: shown"), "turning the homepage off left no audit entry");
      await context.open(owner, "/panel/settings/theme");
      await visible(owner.getByRole("button", { name: context.t("settings.theme.openKnowledgebase"), exact: true }));
      const visitor = await context.page(false);
      await context.open(visitor, "/");
      await visitor.waitForURL((url) => url.pathname === "/panel/auth");
      await context.open(owner, "/");
      await owner.waitForURL((url) => url.pathname === "/panel");
      await visible(owner.getByRole("heading", { name: context.t("dashboard.title") }));
      await context.open(visitor, "/knowledgebase");
      await visible(visitor.locator('[data-modl="page-title"]'));
      expect(new URL(visitor.url()).pathname === "/knowledgebase", `the knowledgebase moved to ${visitor.url()}`);
    } finally {
      await editHomepageSettings(context, (settings) => ({ ...settings, enabled: true }));
    }
    expect((await cards()) === cardsBefore, "turning the homepage off and on changed its cards");
    const returning = await context.page(false);
    await context.open(returning, "/");
    await visible(returning.locator('[data-modl-page="home"]'));
    expect(new URL(returning.url()).pathname === "/", `the homepage did not come back: ${returning.url()}`);
  },
};
