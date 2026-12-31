import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Check, ChevronDown } from 'lucide-react';
import { toastFailure } from '@/api/failure-toast';
import { useAuth } from '@/app/session/use-auth';
import { usePermissions } from '@/app/session/use-permissions';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Popover';
import { PlayerHead } from '@/features/player/PlayerHead';
import { MAX_TICKET_ASSIGNEES } from '@/features/ticket/list/ticket-bulk-actions';
import { useAssignableStaff, useAssignTicketToSelf, useUnassignTicketFromSelf, useUpdateTicket, type PanelTicket } from '@/features/ticket/tickets';
import { sameStaffName } from './staff-name-key';
import { assigneeChoices, isAssigned, matchingChoices, withAssigneeToggled, type AssigneeChoice } from './ticket-assignees';

const SEARCHABLE_FROM = 9;

function AssigneeHead({ choice }: { choice: AssigneeChoice }) {
  if (choice.minecraftUuid !== '') return <PlayerHead uuid={choice.minecraftUuid} />;
  return (
    <span aria-hidden="true" className="flex h-6 w-6 shrink-0 items-center justify-center rounded-sm bg-muted text-[10px] font-bold text-muted-foreground">
      {choice.name.slice(0, 2)}
    </span>
  );
}

interface AssigneeOptionProps {
  choice: AssigneeChoice | null;
  checked: boolean;
  disabled: boolean;
  onPick: () => void;
}

function AssigneeOption({ choice, checked, disabled, onPick }: AssigneeOptionProps) {
  const { t } = useTranslation();
  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={checked}
      disabled={disabled}
      className="flex min-h-9 w-full items-center gap-2 rounded-sm px-2 text-left text-sm hover:bg-muted focus-visible:bg-muted focus-visible:outline-none disabled:pointer-events-none disabled:opacity-50"
      onClick={onPick}
    >
      {choice !== null && <AssigneeHead choice={choice} />}
      <span className="min-w-0 flex-1 truncate">{choice?.name ?? t('tickets.unassigned')}</span>
      {checked && <Check className="h-4 w-4 shrink-0" aria-hidden="true" />}
    </button>
  );
}

export function TicketAssignment({ ticket }: { ticket: PanelTicket }) {
  const { t } = useTranslation();
  const { user } = useAuth();
  const { canAssignTickets } = usePermissions();
  const staff = useAssignableStaff();
  const assignSelf = useAssignTicketToSelf();
  const unassignSelf = useUnassignTicketFromSelf();
  const updateTicket = useUpdateTicket();
  const [isOpen, setIsOpen] = useState(false);
  const [query, setQuery] = useState('');
  const username = user?.username ?? '';
  const { assignedTo } = ticket;

  const choices = assigneeChoices({ name: username, minecraftUuid: user?.minecraftAccount?.uuid ?? '' }, staff, assignedTo);
  const shownNames = choices.filter(({ name }) => isAssigned(assignedTo, name)).map(({ name }) => name).join(', ') || t('tickets.unassigned');
  if (!canAssignTickets) return shownNames;

  const isSaving = assignSelf.isPending || unassignSelf.isPending || updateTicket.isPending;
  const isFull = assignedTo.length >= MAX_TICKET_ASSIGNEES;
  const matching = matchingChoices(choices, query);

  const onError = (error: unknown) => {
    toastFailure(error, { title: t('toast.error'), description: t('ticket.assignment.failed') });
  };

  const changeOpen = (open: boolean) => {
    setIsOpen(open);
    setQuery('');
  };

  const clear = () => {
    changeOpen(false);
    if (assignedTo.length > 0) updateTicket.mutate({ id: ticket.id, data: { assignees: [] } }, { onError });
  };

  const toggle = (name: string) => {
    changeOpen(false);
    if (sameStaffName(name, username)) {
      (isAssigned(assignedTo, name) ? unassignSelf : assignSelf).mutate({ id: ticket.id }, { onError });
      return;
    }
    updateTicket.mutate({ id: ticket.id, data: { assignees: withAssigneeToggled(assignedTo, name) } }, { onError });
  };

  return (
    <Popover open={isOpen} onOpenChange={changeOpen}>
      <PopoverTrigger asChild>
        <Button
          variant="secondary"
          size="sm"
          className="-my-2 h-8 max-w-full gap-2 font-normal"
          aria-label={`${t('ticket.assignment.label')}: ${shownNames}`}
        >
          <span className="truncate">{shownNames}</span>
          <ChevronDown className="h-4 w-4 shrink-0 opacity-50" aria-hidden="true" />
        </Button>
      </PopoverTrigger>
      <PopoverContent align="end" aria-label={t('ticket.assignment.label')} className="flex w-56 flex-col gap-1 overflow-hidden p-1">
        {choices.length >= SEARCHABLE_FROM && (
          <Input
            type="search"
            autoComplete="off"
            className="h-9 shrink-0"
            aria-label={t('ticket.assignment.search')}
            placeholder={t('ticket.assignment.search')}
            value={query}
            onChange={(event) => { setQuery(event.target.value); }}
          />
        )}
        <div className="max-h-72 overflow-y-auto">
          {query === '' && <AssigneeOption choice={null} checked={assignedTo.length === 0} disabled={isSaving} onPick={clear} />}
          {matching.map((choice) => {
            const checked = isAssigned(assignedTo, choice.name);
            return (
              <AssigneeOption
                key={choice.name}
                choice={choice}
                checked={checked}
                disabled={isSaving || (isFull && !checked)}
                onPick={() => { toggle(choice.name); }}
              />
            );
          })}
          {matching.length === 0 && <p className="px-2 py-3 text-sm text-muted-foreground">{t('tickets.filter.noOptions')}</p>}
        </div>
      </PopoverContent>
    </Popover>
  );
}
