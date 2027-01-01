import type { Locator, Page } from "playwright-core";
import { Endpoints } from "../../lib/contract/contract";
import { jsonField, jsonString } from "../../lib/panel/http";
import { createRole, expectOk, issuePunishment, MANUAL_MUTE_ORDINAL, punishmentType, staffMemberWithEmail } from "./flow-api";
import { eventually, expect, holdsFocus, seedPlayer, visible, type Flow, type FlowContext } from "./flow-context";
import { findInJson } from "../json";

const OWNER_EMAIL = "owner@modl.test";
const ACCEPT_TIMEOUT_MS = 30_000;
const ROLLED_BACK_PLAYER = seedPlayer("PixelPanda");
const AUDIT_LOG_PAGE_SIZE = 50;
const RENAMED_MEMBER = "Zoë Иван";

async function signInWithTypedCode(context: FlowContext, enterCode: (page: Page, code: string) => Promise<void>): Promise<void> {
  const page = await context.page(false);
  await context.open(page, "/panel/auth");
  await page.getByRole("textbox", { name: context.t("auth.email") }).fill(OWNER_EMAIL);
  const since = await context.backend.log.mark();
  await page.getByRole("button", { name: context.t("auth.sendCode") }).click();
  const code = await context.loginCode(OWNER_EMAIL, since);
  const field = page.getByRole("textbox", { name: context.t("auth.verificationCode") });
  await visible(field);
  await eventually(async () => holdsFocus(field, false), "the verification code field did not take keyboard focus");
  await enterCode(page, code);
  expect((await field.inputValue()) === code, `the verification code field reads "${await field.inputValue()}"`);
  await page.getByRole("button", { name: context.t("auth.verifyLogin"), exact: true }).click();
  await page.waitForURL((url) => !url.pathname.startsWith("/panel/auth"));
  await visible(page.getByRole("heading", { name: context.t("dashboard.title") }));
}

export const SIGN_IN: Flow = {
  name: "sign in with an email code, typed and pasted with a space",
  async run(context) {
    await signInWithTypedCode(context, async (page, code) => page.keyboard.type(code));
    await context.backend.skipRateLimitWindow();
    await signInWithTypedCode(context, async (page, code) => page.keyboard.insertText(` ${code}`));
  },
};

async function inviteLink(context: FlowContext, inviter: Page, email: string, role: string): Promise<string> {
  await context.open(inviter, "/panel/settings/members");
  await inviter.getByRole("button", { name: context.t("settings.staff.invite"), exact: true }).click();
  const dialog = inviter.getByRole("dialog", { name: context.t("settings.staff.inviteNewStaffMember") });
  await dialog.getByRole("textbox", { name: context.t("settings.staff.email"), exact: true }).fill(email);
  await dialog.getByRole("combobox", { name: context.t("settings.staff.role"), exact: true }).click();
  await inviter.getByRole("option", { name: role, exact: true }).click();
  await dialog.getByRole("button", { name: context.t("settings.staff.createInvitation"), exact: true }).click();
  const link = await inviter.getByRole("textbox", { name: email }).inputValue();
  expect(link.includes("/accept-invitation#token="), `the invitation link looks wrong: ${link.slice(0, 60)}`);
  return link;
}

async function inviteAndAccept(context: FlowContext, inviter: Page, email: string, role: string): Promise<Page> {
  const link = await inviteLink(context, inviter, email, role);
  const invitee = await context.page(false);
  await invitee.goto(link);
  await visible(invitee.getByText(context.t("pages.acceptInvitation.invited", { email }), { exact: true }));
  expect(new URL(invitee.url()).pathname === "/accept-invitation", `the invitation was accepted without asking: ${new URL(invitee.url()).pathname}`);
  await invitee.getByRole("textbox", { name: context.t("settings.panelDisplayName"), exact: true }).fill(`Invited ${email.split("@")[0] ?? email}`);
  await invitee.getByRole("button", { name: context.t("pages.acceptInvitation.submit"), exact: true }).click();
  await invitee.waitForURL((url) => url.pathname === "/panel", { timeout: ACCEPT_TIMEOUT_MS });
  return invitee;
}

export const INVITE: Flow = {
  name: "invite a staff member who chooses a name and accepts",
  async run(context) {
    const email = "moderator@modl.test";
    const invitee = await inviteAndAccept(context, await context.page(true), email, "Moderator");
    const role = await invitee.evaluate(`fetch("/v1/panel/auth/me", { headers: { "X-Modl-Session-Key": localStorage.getItem("modl.sessionKey") || "" } }).then((response) => response.json()).then((profile) => profile.role)`);
    expect(role === "Moderator", `the invitee signed in as ${String(role)}`);
    const { username } = await staffMemberWithEmail(context, email);
    expect(username === "Invited moderator", `the invitee joined as ${username}`);
  },
};

function memberRow(page: Page, { email, role }: { email: string; role: string }): Locator {
  return page.locator("div")
    .filter({ has: page.getByText(email, { exact: true }) })
    .filter({ has: page.getByText(role, { exact: true }) })
    .last();
}

export const MANAGE_LOWER_MEMBERS: Flow = {
  name: "settings/members: a team lead invites, renames, and moves lower staff and cannot touch higher staff",
  async run(context) {
    const lead = { email: "lead@modl.test", role: "Flow Team Lead" };
    const higher = { email: "higher@modl.test", role: "Moderator" };
    const lowerEmail = "helper@modl.test";
    const firstRole = "Flow Helper";
    const secondRole = "Flow Trainee";
    await createRole(context, lead.role, ["admin.staff.manage.members"]);
    await createRole(context, firstRole, []);
    await createRole(context, secondRole, []);
    const owner = await context.page(true);
    await inviteAndAccept(context, owner, higher.email, higher.role);
    const page = await inviteAndAccept(context, owner, lead.email, lead.role);
    await inviteAndAccept(context, page, lowerEmail, firstRole);
    await context.open(page, "/panel/settings/members");
    const editMember = { name: context.t("settings.staff.editMember"), exact: true };
    await memberRow(page, { email: lowerEmail, role: firstRole }).getByRole("button", editMember).click();
    const dialog = page.getByRole("dialog");
    const name = dialog.getByRole("textbox", { name: context.t("settings.panelDisplayName"), exact: true });
    const save = dialog.getByRole("button", { name: context.t("common.save"), exact: true });
    await name.fill("join example.com");
    await visible(dialog.getByText(context.t("settings.profileRejected.displayNameInvalid"), { exact: true }));
    expect(await save.isDisabled(), "a link can be saved as a name");
    await name.fill(RENAMED_MEMBER);
    await dialog.getByRole("combobox", { name: context.t("settings.staff.role"), exact: true }).click();
    await visible(page.getByRole("option", { name: secondRole, exact: true }));
    expect((await page.getByRole("option", { name: higher.role, exact: true }).count()) === 0, "a team lead is offered a role above their own");
    await page.getByRole("option", { name: secondRole, exact: true }).click();
    await save.click();
    await dialog.waitFor({ state: "hidden" });
    await visible(memberRow(page, { email: lowerEmail, role: secondRole }));
    const { role, username } = await staffMemberWithEmail(context, lowerEmail);
    expect(username === RENAMED_MEMBER, `the lower member is named ${username}`);
    expect(role === secondRole, `the lower member holds the role ${String(role)}`);
    const higherRow = memberRow(page, higher);
    await visible(higherRow);
    for (const action of [editMember, { name: context.t("settings.staff.removeStaffMember"), exact: true }]) {
      expect((await higherRow.getByRole("button", action).count()) === 0, `a team lead is offered "${action.name}" on a higher member`);
    }
  },
};

export const ROLLBACK_FROM_STAFF_DETAILS: Flow = {
  name: "roll back a punishment from the audit staff details",
  async run(context) {
    const email = "auditor@modl.test";
    await inviteAndAccept(context, await context.page(true), email, "Admin");
    const staff = await staffMemberWithEmail(context, email);
    const punishmentId = await issuePunishment(context, {
      targetUuid: ROLLED_BACK_PLAYER.uuid,
      issuerName: staff.username,
      issuerId: staff.id,
      type_ordinal: MANUAL_MUTE_ORDINAL,
      reason: "Flow: mute to roll back",
    });
    const page = await context.page(true);
    await context.open(page, "/panel/audit");
    await page.getByRole("tab", { name: context.t("audit.tabStaff") }).click();
    await page.getByRole("button", { name: staff.username, exact: true }).click();
    const details = page.getByRole("dialog").filter({ hasText: context.t("audit.recentPunishmentsIssued") });
    const row = details.locator("tr", { hasText: ROLLED_BACK_PLAYER.name });
    await row.getByRole("button", { name: context.t("audit.rollbackThisPunishment") }).click();
    const confirmation = page.getByRole("alertdialog", { name: context.t("audit.rollbackThisPunishment") });
    await confirmation.getByRole("textbox", { name: context.t("common.reason") }).fill("Flow: issued in error");
    await confirmation.getByRole("button", { name: context.t("common.confirm"), exact: true }).click();
    await visible(page.locator("li", { hasText: context.t("audit.punishmentRolledBack") }));
    await confirmation.waitFor({ state: "hidden" });
    await visible(details);
    const rolledBack = async () => {
      const report = await context.api(`/v1/panel/audit/staff/${encodeURIComponent(staff.username)}/details?period=30d`);
      return jsonField(findInJson(report.json, (candidate) => jsonString(candidate, "id") === punishmentId), "rolledBack") === true;
    };
    await eventually(rolledBack, "the punishment is not rolled back in the staff details");
  },
};

async function fillAuditLogPastOnePage(context: FlowContext): Promise<void> {
  const type = Endpoints.punishmentType(MANUAL_MUTE_ORDINAL);
  const staffDescription = jsonString(await punishmentType(context, MANUAL_MUTE_ORDINAL), "staffDescription") ?? "";
  try {
    for (let change = 1; change <= AUDIT_LOG_PAGE_SIZE; change += 1) {
      await expectOk(context, "PATCH", type, { staffDescription: `Flow description ${String(change)}` });
    }
  } finally {
    await expectOk(context, "PATCH", type, { staffDescription });
  }
}

export const AUDIT_LOG: Flow = {
  name: "read the audit log and load older entries",
  async run(context) {
    const roleName = "Flow Analyst";
    await createRole(context, roleName, ["admin.audit.view.analytics"]);
    await fillAuditLogPastOnePage(context);
    await context.backend.skipRateLimitWindow();
    const page = await context.page(true);
    await context.open(page, "/panel/audit");
    await page.getByRole("tab", { name: context.t("audit.tabLog"), exact: true }).click();
    const entries = page.getByRole("tabpanel").getByRole("listitem");
    await visible(entries.filter({ hasText: "Changed punishment type" }));
    expect((await entries.count()) === AUDIT_LOG_PAGE_SIZE, `the audit log starts with ${String(await entries.count())} entries`);
    await page.getByRole("button", { name: context.t("common.showMore"), exact: true }).click();
    await visible(entries.filter({ hasText: `Created staff role: ${roleName}` }));
    const analyst = await inviteAndAccept(context, await context.page(true), "analyst@modl.test", roleName);
    await context.open(analyst, "/panel/audit");
    await visible(analyst.getByRole("tab", { name: context.t("audit.tabOverview"), exact: true }));
    expect((await analyst.getByRole("tab", { name: context.t("audit.tabLog"), exact: true }).count()) === 0, "a role without the audit log permission sees the Log tab");
  },
};
