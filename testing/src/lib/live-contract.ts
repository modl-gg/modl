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
  watch: (uuid: string) => `/v1/panel/live-moderation/watch/${encodeURIComponent(uuid)}`,
  chatLog: "/v3/minecraft/players/chat-log",
  chatLogs: (uuid: string) => `/v1/minecraft/players/${encodeURIComponent(uuid)}/chat-logs?limit=50`,
} as const;

export const LiveChatModes = {
  off: "LIVE_CHAT_MODE_OFF",
  measure: "LIVE_CHAT_MODE_MEASURE",
  observe: "LIVE_CHAT_MODE_OBSERVE",
  act: "LIVE_CHAT_MODE_ACT",
} as const;

export const LiveVoiceModes = {
  off: "LIVE_VOICE_MODE_OFF",
  measure: "LIVE_VOICE_MODE_MEASURE",
  observe: "LIVE_VOICE_MODE_OBSERVE",
} as const;

export const LiveVoiceScopes = {
  watched: "LIVE_VOICE_SCOPE_WATCHED",
} as const;

export const VoiceLogKinds = {
  disruptive: "VOICE_LOG_KIND_DISRUPTIVE",
  transcript: "VOICE_LOG_KIND_TRANSCRIPT",
} as const;

export const LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT = { kind: "PROCESSING_ACKNOWLEDGEMENT_KIND_LIVE_TRANSCRIPTION", textRevision: 1 } as const;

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
  disagreed: "AUTOMOD_EPISODE_DECISION_DISAGREED",
} as const;

export const LiveErrors = {
  outcomeNotReady: "LIVE_OUTCOME_NOT_READY",
  ruleInvalid: "LIVE_RULE_INVALID",
  voiceOff: "LIVE_VOICE_OFF",
  speakerRefused: "VOICE_SEGMENT_SPEAKER_REFUSED",
} as const;

export const LivePlayerTexts = {
  blocked: /Your message was not sent because it breaks the chat rules\./,
  warned: /Your message breaks the chat rules\. Keep it up and staff will be notified\./,
} as const;

export const LiveStaffTexts = {
  raid: /\[Live: possible chat raid on \S+, \d+ players\]/,
} as const;

export const AUTOMOD_SUBJECT = (player: string) => `Automod: ${player}`;
