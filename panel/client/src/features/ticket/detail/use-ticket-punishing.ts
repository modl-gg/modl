import { useState, type Dispatch, type SetStateAction } from 'react';
import { usePermissions } from '@/app/session/use-permissions';
import type { PlayerPunishmentData } from '@/features/punishment/issue/PlayerPunishment';
import { hasPunishmentTypes } from '@/features/punishment/issue/punishment-categories';
import { usePunishmentTypeCatalog } from '@/features/punishment/issue/use-punishment-type-catalog';
import { usePunishmentTypes } from '@/features/punishment/punishments';
import { ticketCategoryOf } from '@/features/ticket/ticket-view';
import { isReportCategory } from '@/features/ticket/ticket-categories';
import type { PanelTicket } from '@/features/ticket/tickets';
import { quickActionOf, type ReplyChoice, type ResolvedChoice } from '../messages/quick-actions';

export interface TicketPunishing {
  readonly isOpen: boolean;
  readonly finish: () => void;
  readonly form: PlayerPunishmentData;
  readonly setForm: Dispatch<SetStateAction<PlayerPunishmentData>>;
  readonly catalog: ReturnType<typeof usePunishmentTypeCatalog>;
  readonly punishmentTypes: ReturnType<typeof usePunishmentTypes>;
}

export function useTicketPunishing(ticket: PanelTicket, picked: ReplyChoice, choice: ResolvedChoice): TicketPunishing {
  const { canReadPunishmentTypes } = usePermissions();
  const punishmentTypes = usePunishmentTypes({ enabled: canReadPunishmentTypes });
  const catalog = usePunishmentTypeCatalog(punishmentTypes.data);
  const [form, setForm] = useState<PlayerPunishmentData>({});
  const [finishedFor, setFinishedFor] = useState<ReplyChoice | null>(null);
  const isOpen = !ticket.locked
    && picked !== finishedFor
    && ticket.reportedPlayerUuid !== ''
    && isReportCategory(ticketCategoryOf(ticket))
    && quickActionOf(choice)?.showPunishment === true
    && (punishmentTypes.isLoadingError || hasPunishmentTypes(catalog.permittedTypesByCategory));

  const finish = () => { setFinishedFor(picked); };

  return { isOpen, finish, form, setForm, catalog, punishmentTypes };
}
