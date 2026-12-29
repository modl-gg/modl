type NullableString = string | null | undefined;

function normalizeEnumValue(value: NullableString): string {
  if (!value) return "";
  return value.trim().toLowerCase().replace(/[\s-]+/g, "_");
}

const TICKET_STATUSES = ["unfinished", "open", "closed"] as const;
const APPEAL_STATUSES = ["open", "under_review", "pending_player_response", "approved", "rejected", "closed"] as const;

export type NormalizedTicketStatus = typeof TICKET_STATUSES[number];
export type NormalizedAppealStatus = typeof APPEAL_STATUSES[number];

function canonicalStatus<Status extends string>(statuses: readonly Status[], fallback: Status, value: NullableString): Status {
  const normalized = normalizeEnumValue(value);
  return statuses.find((status) => status === normalized) ?? fallback;
}

export function normalizeTicketStatus(value: NullableString): NormalizedTicketStatus {
  return canonicalStatus(TICKET_STATUSES, "open", value);
}

export function isClosedTicketStatus(value: NullableString): boolean {
  return normalizeTicketStatus(value) === "closed";
}

export function normalizeAppealStatus(value: NullableString): NormalizedAppealStatus {
  return canonicalStatus(APPEAL_STATUSES, "open", value);
}

export function isTerminalAppealStatus(value: NullableString): boolean {
  const status = normalizeAppealStatus(value);
  return status === "approved" || status === "rejected" || status === "closed";
}

export function deriveAppealStatus(workflowStatus: NullableString, ticketStatus: NullableString): NormalizedAppealStatus {
  if (workflowStatus && isTerminalAppealStatus(workflowStatus)) {
    return normalizeAppealStatus(workflowStatus);
  }
  if (isClosedTicketStatus(ticketStatus)) {
    return "closed";
  }
  return normalizeAppealStatus(workflowStatus || ticketStatus);
}
