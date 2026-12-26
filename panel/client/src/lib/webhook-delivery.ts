export const WEBHOOK_DELIVERY_EVENTS = ['newTickets', 'newPunishments', 'auditLogs', 'automod', 'test'] as const;
export type WebhookDeliveryEvent = typeof WEBHOOK_DELIVERY_EVENTS[number];

export const WEBHOOK_FAILURE_REASONS = ['REJECTED', 'RATE_LIMITED', 'DISCORD_ERROR', 'UNREACHABLE', 'INVALID_URL'] as const;
export type WebhookFailureReason = typeof WEBHOOK_FAILURE_REASONS[number];

export interface WebhookDeliveryFailureInfo {
  failedAt: number;
  event: WebhookDeliveryEvent;
  reason: WebhookFailureReason;
  httpStatus: number;
}

export interface ReportedDeliveryFailure {
  readonly failedAt: bigint;
  readonly event: string;
  readonly reason: string;
  readonly httpStatus: number;
}

export function webhookDeliveryFailureOf(failure: ReportedDeliveryFailure | undefined): WebhookDeliveryFailureInfo | undefined {
  const event = WEBHOOK_DELIVERY_EVENTS.find((candidate) => candidate === failure?.event);
  const reason = WEBHOOK_FAILURE_REASONS.find((candidate) => candidate === failure?.reason);
  if (failure === undefined || event === undefined || reason === undefined) return undefined;
  return { failedAt: Number(failure.failedAt), event, reason, httpStatus: failure.httpStatus };
}
