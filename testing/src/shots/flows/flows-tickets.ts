import type { Page } from "playwright-core";
import { Endpoints } from "../../lib/contract/contract";
import { EXAMPLE_PLAYER } from "../../seed/dataset";
import { sleep } from "../../lib/util";
import { createRole, expectOk, expectTicketClosed } from "./flow-api";
import { attachFile, choosePunishmentType, eventually, expect, INSULT_REPORT, occurrences, responseDuring, rewriteAnswers, SETTLE_MS, visible, type Flow } from "./flow-context";

const LOST_ITEMS = "Lost my items";
const PROGRESS_LABEL = "in progress";
const ACCEPT_REPLY = "we have accepted this and the reported player will be receiving a punishment";
const GENERIC_ACCEPTANCE = "Report accepted - punishment has been issued.";

async function shownInMessageList(page: Page, text: string): Promise<boolean> {
  const item = page.getByText(text).first();
  const container = page.locator("[data-ticket-messages]", { has: item });
  const [itemBox, containerBox] = await Promise.all([item.boundingBox(), container.boundingBox()]);
  if (itemBox === null || containerBox === null) return false;
  return itemBox.y >= containerBox.y - 1 && itemBox.y + itemBox.height <= containerBox.y + containerBox.height + 1;
}

export const TICKET_REPLY: Flow = {
  name: "reply to a ticket",
  async run(context) {
    const reply = "Flow: we restored your items.";
    const attachment = "flow-restored-items.txt";
    const id = await context.ticketIdWithSubject(LOST_ITEMS);
    const page = await context.page(true);
    await context.openTicket(page, id);
    const send = page.getByRole("button", { name: context.t("ticket.send") });
    await attachFile(page.getByRole("button", { name: context.t("upload.attachFiles") }), { name: attachment, mimeType: "text/plain", buffer: Buffer.from("restored items\n") });
    await visible(page.getByText(context.t("ticket.pendingFile")));
    expect(await send.isDisabled(), "Send is enabled with an attachment and no text");
    await page.getByRole("textbox", { name: context.t("ticket.replyLabel") }).fill(reply);
    await eventually(async () => send.isEnabled(), "Send stays disabled after typing the reply");
    await send.click();
    await eventually(async () => {
      const text = (await context.api(Endpoints.ticket(id))).text;
      return text.includes(reply) && text.includes(attachment);
    }, "the reply with its attachment is not on the ticket");
    await visible(page.getByText(reply));
    await eventually(async () => shownInMessageList(page, reply), "the new reply is scrolled out of the ticket's message list");
  },
};

export const REPLY_SURVIVES_THE_FIRST_STAFF_RECORD: Flow = {
  name: "a typed reply stays when the owner gets a staff record",
  async run(context) {
    const reply = "Flow: still here";
    const page = await context.page(true);
    let recorded = false;
    await rewriteAnswers(page, Endpoints.profile, ({ id, ...unrecorded }) => (recorded ? { ...unrecorded, id: id ?? "flow-owner" } : unrecorded));
    await context.openTicket(page, await context.ticketIdWithSubject(LOST_ITEMS));
    const box = page.getByRole("textbox", { name: context.t("ticket.replyLabel") });
    await box.fill(reply);
    recorded = true;
    await responseDuring(page, Endpoints.profile, async () => createRole(context, "Flow staff record", ["ticket.view.all"]));
    await sleep(SETTLE_MS);
    expect((await box.inputValue()) === reply, `the reply reads "${await box.inputValue()}" after the owner got a staff record`);
  },
};

export const TICKET_ACCESSIBLE_NAMES: Flow = {
  name: "ticket list controls and form fields have names and the ticket parts have headings",
  async run(context) {
    const page = await context.page(true);
    await context.open(page, "/panel/tickets");
    const rowBoxes = page.locator("tbody").getByRole("checkbox");
    await visible(rowBoxes);
    const rowNames = await Promise.all((await rowBoxes.all()).map(async (box) => box.getAttribute("aria-label")));
    expect(rowNames.every((name) => name !== null && name.trim() !== ""), "a ticket row checkbox has no accessible name");
    await visible(page.getByRole("button", { name: context.t("tickets.previousPage"), exact: true }));
    await visible(page.getByRole("button", { name: context.t("tickets.nextPage"), exact: true }));
    await context.openTicket(page, await context.ticketIdWithSubject(LOST_ITEMS));
    await visible(page.getByRole("region", { name: context.t("ticket.tabs.conversation") }));
    await visible(page.getByRole("region", { name: context.t("ticket.tabs.notes") }).getByRole("button", { name: context.t("ticket.notes.addStaffNote") }));
    const visitor = await context.page(false);
    await context.open(visitor, "/submit-ticket/application");
    await visible(visitor.getByRole("combobox", { name: "Position", exact: true }));
  },
};

export const TICKET_LIST_RETURN: Flow = {
  name: "Back to tickets returns to the filtered list a ticket was opened from",
  async run(context) {
    const id = await context.ticketIdWithSubject(LOST_ITEMS);
    await expectOk(context, "POST", `${Endpoints.ticket(id)}/tags`, { tag: PROGRESS_LABEL });
    const page = await context.page(true);
    const filtered = (url: URL): boolean => url.pathname === "/panel/tickets" && url.searchParams.get("label") === PROGRESS_LABEL;
    const back = page.getByRole("button", { name: context.t("ticket.backToTickets"), exact: true });
    await context.open(page, "/panel/tickets");
    await page.getByRole("button", { name: context.t("tickets.label"), exact: true }).first().click();
    const option = page.getByRole("group", { name: context.t("tickets.label"), exact: true }).getByRole("checkbox", { name: PROGRESS_LABEL, exact: true });
    await option.click();
    expect((await option.getAttribute("aria-checked")) === "true", "the chosen label is not checked in the filter");
    await page.waitForURL(filtered);
    await page.getByRole("link", { name: LOST_ITEMS }).first().click();
    await page.waitForURL((url) => url.pathname === `/panel/tickets/${encodeURIComponent(id)}`);
    await back.click();
    await page.waitForURL(filtered);
    await visible(page.getByRole("link", { name: LOST_ITEMS }));
    await context.openTicket(page, id);
    await back.click();
    await page.waitForURL((url) => url.pathname === "/panel/tickets" && url.search === "");
  },
};

export const LINKED_TICKETS: Flow = {
  name: "the linked tickets form names reports by their full id",
  async run(context) {
    const id = await context.ticketIdWithSubject(INSULT_REPORT);
    const window = await context.openPlayerWindow(await context.page(true), EXAMPLE_PLAYER);
    await window.getByRole("tab", { name: context.t("player.tabs.history") }).click();
    const entry = window.locator("div.rounded-lg.border", { hasText: "Toxic behaviour toward other players" }).first();
    await entry.getByRole("button", { name: context.t("common.showMore") }).click();
    await entry.getByRole("button", { name: context.t("player.tabs.tickets"), exact: true }).click();
    await entry.getByRole("button", { name: context.t("player.addTicketNamed", { ticket: id }), exact: true }).click();
    await visible(entry.getByText(id));
    await entry.getByRole("button", { name: context.t("common.cancel"), exact: true }).click();
  },
};

export const ACCEPT_REPORT: Flow = {
  name: "accept a chat report and punish from the ticket",
  async run(context) {
    const id = await context.ticketIdWithSubject(INSULT_REPORT);
    const before = await context.playerText(EXAMPLE_PLAYER.uuid);
    const page = await context.page(true);
    await context.openTicket(page, id);
    await page.getByRole("combobox", { name: context.t("ticket.quickReply") }).click();
    await page.getByRole("option", { name: "Accept", exact: true }).click();
    await choosePunishmentType(context, page.getByRole("region", { name: /^Punish / }), "Chat Abuse");
    await page.getByRole("radiogroup", { name: context.t("punishment.severity") }).getByRole("radio", { name: context.t("punishment.severityRegular") }).click();
    await page.getByRole("button", { name: /and close ticket$/ }).click();
    await eventually(async () => (await context.playerText(EXAMPLE_PLAYER.uuid)).length > before.length, "no punishment was added to the reported player");
    const report = await expectTicketClosed(context, id, "the report was not closed by the punishment");
    await visible(page.getByText(context.t("ticket.reopen.locked")));
    expect(occurrences(report, ACCEPT_REPLY) === 1, `the report holds the Accept reply ${String(occurrences(report, ACCEPT_REPLY))} times`);
    expect(!report.includes(GENERIC_ACCEPTANCE), "the report was closed with the generic line instead of the drafted Accept reply");
    await visible(page.getByText(ACCEPT_REPLY));
  },
};
