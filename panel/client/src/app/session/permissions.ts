export const SUPER_ADMIN_ROLE = 'Super Admin';

export const PERMISSIONS = {
  ADMIN_SETTINGS_VIEW: 'admin.settings.view',
  ADMIN_SETTINGS_VIEW_PUNISHMENTS: 'admin.settings.view.punishments',
  ADMIN_SETTINGS_VIEW_CONTENT: 'admin.settings.view.content',
  ADMIN_SETTINGS_MODIFY: 'admin.settings.modify',
  ADMIN_SETTINGS_MODIFY_PUNISHMENTS: 'admin.settings.modify.punishments',
  ADMIN_SETTINGS_MODIFY_CONTENT: 'admin.settings.modify.content',
  ADMIN_SETTINGS_VIEW_STORAGE: 'admin.settings.view.storage',
  ADMIN_SETTINGS_MODIFY_STORAGE: 'admin.settings.modify.storage',
  ADMIN_STAFF_MANAGE: 'admin.staff.manage',
  ADMIN_STAFF_MANAGE_MEMBERS: 'admin.staff.manage.members',
  ADMIN_STAFF_MANAGE_ROLES: 'admin.staff.manage.roles',
  ADMIN_AUDIT_VIEW: 'admin.audit.view',
  ADMIN_AUDIT_VIEW_DASHBOARD: 'admin.audit.view.dashboard',
  ADMIN_AUDIT_VIEW_ANALYTICS: 'admin.audit.view.analytics',
  ADMIN_AUDIT_VIEW_LOGS: 'admin.audit.view.logs',

  PUNISHMENT_VIEW: 'punishment.view',
  PUNISHMENT_MODIFY: 'punishment.modify',
  PUNISHMENT_MODIFY_PARDON: 'punishment.modify.pardon',
  PUNISHMENT_MODIFY_DURATION: 'punishment.modify.duration',
  PUNISHMENT_MODIFY_NOTE: 'punishment.modify.note',
  PUNISHMENT_MODIFY_EVIDENCE: 'punishment.modify.evidence',
  PUNISHMENT_MODIFY_OPTIONS: 'punishment.modify.options',
  PUNISHMENT_MODIFY_TICKETS: 'punishment.modify.tickets',

  PLAYER_NOTE: 'player.note',
  PLAYER_WARN: 'player.warn',

  APPEAL_MODIFY: 'appeal.modify',

  STAFF_CHAT_TOGGLE: 'staff.chat.toggle',
  STAFF_CHAT_CLEAR: 'staff.chat.clear',
  STAFF_CHAT_SLOW: 'staff.chat.slow',
  STAFF_MODACTIONS: 'staff.modactions',
  STAFF_INTERCEPT: 'staff.intercept',
  STAFF_CHATLOGS: 'staff.chatlogs',
  STAFF_COMMANDLOGS: 'staff.commandlogs',
  STAFF_VOICELOGS: 'staff.voicelogs',

  TICKET_VIEW_ALL: 'ticket.view.all',
  TICKET_VIEW_ALL_NOTES: 'ticket.view.all.notes',
  TICKET_REPLY_ALL: 'ticket.reply.all',
  TICKET_REPLY_ALL_NOTES: 'ticket.reply.all.notes',
  TICKET_CLOSE_ALL: 'ticket.close.all',
  TICKET_MANAGE: 'ticket.manage',
  TICKET_MANAGE_TAGS: 'ticket.manage.tags',
  TICKET_MANAGE_HIDE: 'ticket.manage.hide',

  REPLAY_SHARE: 'replay.share',

  VOICE_LISTEN: 'voice.listen',
  VOICE_CAPTURE: 'voice.capture',
  VOICE_WATCH: 'voice.watch',
  VOICE_SHARE: 'voice.share',
} as const;

export const PUNISHMENT_APPLY_PREFIX = 'punishment.apply.';

export function canViewPlayers(granted: readonly string[]): boolean {
  return granted.some((permission) => permission === PERMISSIONS.PUNISHMENT_VIEW
    || permission === PERMISSIONS.PUNISHMENT_MODIFY
    || permission.startsWith(PUNISHMENT_APPLY_PREFIX));
}

export function punishmentApplyPermission(punishmentTypeOrdinal: number): string {
  return `${PUNISHMENT_APPLY_PREFIX}${punishmentTypeOrdinal.toString()}`;
}

export function canAttachTicketsAtCreation(granted: readonly string[]): boolean {
  return granted.includes(PERMISSIONS.PUNISHMENT_MODIFY_TICKETS) && granted.includes(PERMISSIONS.TICKET_CLOSE_ALL);
}

export interface DashboardFeedAccess {
  readonly assignedTicketUpdates: boolean;
  readonly tickets: boolean;
  readonly punishments: boolean;
}

export function dashboardFeedAccess(granted: readonly string[]): DashboardFeedAccess {
  const dashboard = granted.includes(PERMISSIONS.ADMIN_AUDIT_VIEW_DASHBOARD);
  const viewsTickets = granted.includes(PERMISSIONS.TICKET_VIEW_ALL);
  return {
    assignedTicketUpdates: viewsTickets,
    tickets: dashboard && viewsTickets,
    punishments: dashboard && canViewPlayers(granted),
  };
}

export interface PlayerProfileAccess {
  readonly tickets: boolean;
  readonly punish: boolean;
  readonly voiceData: boolean;
  readonly voiceLogs: boolean;
  readonly voiceWatch: boolean;
}

export function playerProfileAccess(granted: readonly string[], canApplyAnyPunishmentType: boolean, superAdmin: boolean, liveVoiceActive: boolean): PlayerProfileAccess {
  return {
    tickets: granted.includes(PERMISSIONS.TICKET_VIEW_ALL),
    punish: canApplyAnyPunishmentType,
    voiceData: superAdmin,
    voiceLogs: granted.includes(PERMISSIONS.STAFF_VOICELOGS) && canViewPlayers(granted),
    voiceWatch: liveVoiceActive && granted.includes(PERMISSIONS.VOICE_WATCH),
  };
}

export function canListenToVoice(granted: readonly string[]): boolean {
  return granted.includes(PERMISSIONS.VOICE_LISTEN) && canViewPlayers(granted);
}

export interface AiDecision {
  readonly suggestedType: number | null;
  readonly punished: boolean;
}

export interface AiDecisionAccess {
  readonly apply: boolean;
  readonly confirm: boolean;
  readonly dismiss: boolean;
}

export function aiDecisionAccess(granted: readonly string[], { suggestedType, punished }: AiDecision): AiDecisionAccess {
  return {
    apply: suggestedType !== null && granted.includes(PERMISSIONS.TICKET_CLOSE_ALL)
      && granted.includes(punishmentApplyPermission(suggestedType)),
    confirm: granted.includes(PERMISSIONS.PUNISHMENT_MODIFY),
    dismiss: granted.includes(PERMISSIONS.TICKET_REPLY_ALL) && (!punished || granted.includes(PERMISSIONS.PUNISHMENT_MODIFY_PARDON)),
  };
}

export interface TicketNoteAccess {
  readonly canView: boolean;
  readonly canAdd: boolean;
}

export function ticketNoteAccess(granted: readonly string[]): TicketNoteAccess {
  return {
    canView: granted.includes(PERMISSIONS.TICKET_VIEW_ALL_NOTES),
    canAdd: granted.includes(PERMISSIONS.TICKET_REPLY_ALL_NOTES),
  };
}

export interface TicketConversationAccess {
  readonly canReply: boolean;
  readonly canReopen: boolean;
}

export function ticketConversationAccess(granted: readonly string[]): TicketConversationAccess {
  const canReply = granted.includes(PERMISSIONS.TICKET_REPLY_ALL);
  return { canReply, canReopen: canReply && granted.includes(PERMISSIONS.TICKET_CLOSE_ALL) };
}
