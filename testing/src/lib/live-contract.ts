const SETTINGS = "/v1/panel/settings/live-moderation";

export const LiveEndpoints = {
  settings: SETTINGS,
  dataFlow: `${SETTINGS}/data-flow`,
  test: `${SETTINGS}/test`,
  stats: `${SETTINGS}/stats`,
  health: `${SETTINGS}/health`,
  episodes: (ticketId: string) => `/v1/panel/tickets/${encodeURIComponent(ticketId)}/automod-episodes`,
  decide: (ticketId: string, episodeId: string, decision: "apply" | "dismiss") =>
    `/v1/panel/tickets/${encodeURIComponent(ticketId)}/automod-episodes/${encodeURIComponent(episodeId)}/${decision}`,
  playerTickets: (uuid: string) => `/v1/panel/tickets/player/${encodeURIComponent(uuid)}`,
  chatLogs: (uuid: string) => `/v1/minecraft/players/${encodeURIComponent(uuid)}/chat-logs?limit=50`,
} as const;

export const LiveChatModes = {
  off: "LIVE_CHAT_MODE_OFF",
  measure: "LIVE_CHAT_MODE_MEASURE",
  observe: "LIVE_CHAT_MODE_OBSERVE",
  act: "LIVE_CHAT_MODE_ACT",
} as const;

export const LiveRuleActions = {
  flag: "LIVE_RULE_ACTION_FLAG",
  warn: "LIVE_RULE_ACTION_WARN",
  block: "LIVE_RULE_ACTION_BLOCK",
} as const;

export const LiveMatchModes = {
  wholeWord: "LIVE_MATCH_MODE_WHOLE_WORD",
  anywhere: "LIVE_MATCH_MODE_ANYWHERE",
} as const;

export const LiveOutcomeModes = {
  flag: "LIVE_OUTCOME_MODE_FLAG",
  act: "LIVE_OUTCOME_MODE_ACT",
} as const;

export const LiveLadderStates = {
  normal: "LIVE_LADDER_STATE_NORMAL",
} as const;

export const AutomodDecisions = {
  pending: "AUTOMOD_EPISODE_DECISION_PENDING",
  agreed: "AUTOMOD_EPISODE_DECISION_AGREED",
} as const;

export const LiveErrors = {
  outcomeNotReady: "LIVE_OUTCOME_NOT_READY",
  ruleInvalid: "LIVE_RULE_INVALID",
} as const;

export const LivePlayerTexts = {
  blocked: /Your message was not sent because it breaks the chat rules\./,
  warned: /Your message breaks the chat rules\. Keep it up and staff will be notified\./,
} as const;

export const LiveStaffTexts = {
  raid: /\[Live: possible chat raid on \S+, \d+ players\]/,
} as const;

export const AUTOMOD_SUBJECT = (player: string) => `Automod: ${player}`;
