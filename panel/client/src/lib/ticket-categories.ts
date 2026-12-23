export const TICKET_CATEGORIES = ['bug', 'player', 'chat', 'appeal', 'application', 'support'] as const;

export type TicketCategory = (typeof TICKET_CATEGORIES)[number];

interface TicketCategoryTraits {
  readonly labelKey: string;
  readonly formTitleKey: string;
  readonly report: boolean;
  readonly appeal: boolean;
  readonly aliases: readonly string[];
  readonly legacyQuickResponseAliases: readonly string[];
}

const TRAITS = {
  bug: {
    labelKey: 'tickets.bugReport',
    formTitleKey: 'playerTicket.completeBugReport',
    report: false,
    appeal: false,
    aliases: ['bug_report'],
    legacyQuickResponseAliases: [],
  },
  player: {
    labelKey: 'tickets.playerReport',
    formTitleKey: 'playerTicket.completePlayerReport',
    report: true,
    appeal: false,
    aliases: ['player_report'],
    legacyQuickResponseAliases: [],
  },
  chat: {
    labelKey: 'tickets.chatReport',
    formTitleKey: 'playerTicket.completeChatReport',
    report: true,
    appeal: false,
    aliases: ['chat_report'],
    legacyQuickResponseAliases: [],
  },
  appeal: {
    labelKey: 'ticket.category.appeal',
    formTitleKey: 'playerTicket.completeTicket',
    report: false,
    appeal: true,
    aliases: ['ban_appeal'],
    legacyQuickResponseAliases: ['punishment_appeal'],
  },
  application: {
    labelKey: 'ticket.category.application',
    formTitleKey: 'playerTicket.staffApplication',
    report: false,
    appeal: false,
    aliases: ['staff', 'staff_application', 'apply'],
    legacyQuickResponseAliases: [],
  },
  support: {
    labelKey: 'tickets.support',
    formTitleKey: 'playerTicket.completeSupportRequest',
    report: false,
    appeal: false,
    aliases: ['general_support'],
    legacyQuickResponseAliases: [],
  },
} as const satisfies Record<TicketCategory, TicketCategoryTraits>;

const UNKNOWN_FORM_TITLE_KEY = 'playerTicket.completeTicket';

export function ticketCategoryOfId(id: string): TicketCategory | undefined {
  return TICKET_CATEGORIES.find((category) => category === id);
}

export function ticketCategoryOfName(name: string): TicketCategory | undefined {
  const normalized = name.trim().toLowerCase();
  return TICKET_CATEGORIES.find((category) => category === normalized || namesCategory(category, normalized));
}

function namesCategory(category: TicketCategory, normalizedName: string): boolean {
  const traits: TicketCategoryTraits = TRAITS[category];
  return traits.aliases.includes(normalizedName) || traits.legacyQuickResponseAliases.includes(normalizedName);
}

export function ticketCategoryAliases(category: TicketCategory): readonly string[] {
  return TRAITS[category].aliases;
}

export function ticketCategoryLabelKey(category: TicketCategory): string {
  return TRAITS[category].labelKey;
}

export function ticketFormTitleKey(category: TicketCategory | undefined): string {
  return category === undefined ? UNKNOWN_FORM_TITLE_KEY : TRAITS[category].formTitleKey;
}

export function isReportCategory(category: TicketCategory): boolean {
  return TRAITS[category].report;
}

export function offersAppealTools(category: TicketCategory): boolean {
  return TRAITS[category].appeal;
}
