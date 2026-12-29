import { Endpoints } from "../../lib/contract/contract";
import { apiErrorCode, HttpStatus, jsonArray, jsonString, type HttpSession } from "../../lib/panel/http";
import { issuedSessionKey, SignInClient } from "../../lib/panel/sign-in";
import type { ScenarioContext } from "../framework/framework";

export interface InvitedStaff {
  staffId: string;
  session: HttpSession;
}

export function fragmentToken(link: string | null): string | null {
  return link === null ? null : new URLSearchParams(new URL(link).hash.slice(1)).get("token");
}

export async function staffIdOf(t: ScenarioContext, owner: SignInClient, email: string): Promise<string | null> {
  const listed = await owner.request(Endpoints.staffSecurity);
  t.require(listed.status === HttpStatus.ok, `the staff security list answered ${listed.status}`);
  const entry = jsonArray(listed.json, "entries").find((candidate) => jsonString(candidate, "email")?.toLowerCase() === email.toLowerCase());
  return jsonString(entry, "staffId");
}

export async function removeStaff(t: ScenarioContext, owner: SignInClient, staffId: string): Promise<void> {
  const removed = await owner.request(Endpoints.staffMember(staffId), "DELETE");
  t.check("the removal is accepted", removed.status === HttpStatus.ok || removed.status === HttpStatus.noContent,
    { status: removed.status, code: apiErrorCode(removed) });
}

export async function inviteStaff(t: ScenarioContext, owner: SignInClient, role: string): Promise<InvitedStaff> {
  const username = t.playerName("Staff");
  const email = `${username.toLowerCase()}@modl.test`;
  const invited = await owner.request(Endpoints.staffInvite, "POST", { email, role });
  t.require(invited.status === HttpStatus.created, `the invitation answered ${invited.status} ${apiErrorCode(invited) ?? ""}`);
  const token = fragmentToken(jsonString(jsonArray(invited.json, "inviteLinks")[0], "url"));
  t.require(token !== null, "the invitation has no link");
  const session = t.instance.anonymousSession();
  const accepted = await new SignInClient(session).request(Endpoints.invitationAccept, "POST", { token, username });
  t.require(accepted.status === HttpStatus.ok && issuedSessionKey(accepted) !== null, `accepting the invitation answered ${accepted.status} ${apiErrorCode(accepted) ?? ""}`);
  const staffId = await staffIdOf(t, owner, email);
  t.require(staffId !== null, `${username} accepted the invitation but is not on the staff list`);
  return { staffId, session };
}
