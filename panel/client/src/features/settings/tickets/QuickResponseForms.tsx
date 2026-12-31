import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { TFunction } from 'i18next';
import { Button } from '@/components/ui/Button';
import { Checkbox } from '@/components/ui/Checkbox';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { Switch } from '@/components/ui/Switch';
import { Textarea } from '@/components/ui/Textarea';
import { QUICK_REPLY_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import type { QuickResponseAction, QuickResponseCategory } from '@/features/ticket/quick-responses';
import { newSettingsEntryId } from '@/features/settings/tickets/settings-ids';
import type { QuickResponseActionDraft, QuickResponseCategoryDraft } from '@/features/settings/tickets/quick-response-config';
import {
  isReportCategory,
  offersAppealTools,
  ticketCategoryLabelKey,
  ticketCategoryOfName,
  TICKET_CATEGORIES,
  type TicketCategory,
} from '@/features/ticket/ticket-categories';

type AppealAction = NonNullable<QuickResponseAction['appealAction']>;

const APPEAL_ACTIONS: readonly AppealAction[] = ['none', 'pardon', 'reduce', 'reject'];

const APPEAL_ACTION_LABEL_KEYS: Record<AppealAction, string> = {
  none: 'settings.tickets.appealNoAction',
  pardon: 'settings.tickets.appealPardon',
  reduce: 'settings.tickets.appealReduce',
  reject: 'settings.tickets.appealReject',
};

export function ticketTypeLabel(type: string, t: TFunction): string {
  const category = ticketCategoryOfName(type);
  if (category !== undefined) return t(ticketCategoryLabelKey(category));
  return type
    .split('_')
    .map((word) => (word === '' ? word : word.charAt(0).toUpperCase() + word.slice(1)))
    .join(' ');
}

function coversCategory(ticketTypes: readonly string[], predicate: (category: TicketCategory) => boolean): boolean {
  return ticketTypes.some((type) => {
    const category = ticketCategoryOfName(type);
    return category !== undefined && predicate(category);
  });
}

function withoutCategory(ticketTypes: readonly string[], category: TicketCategory): string[] {
  return ticketTypes.filter((type) => ticketCategoryOfName(type) !== category);
}

function isAppealAction(value: string): value is AppealAction {
  return APPEAL_ACTIONS.some((action) => action === value);
}

interface ActionDraft {
  name: string;
  message: string;
  closeTicket: boolean;
  showPunishment: boolean;
  appealAction: AppealAction;
}

function actionDraftOf(action: QuickResponseAction | null): ActionDraft {
  return {
    name: action?.name ?? '',
    message: action?.message ?? '',
    closeTicket: action?.closeTicket ?? false,
    showPunishment: action?.showPunishment ?? false,
    appealAction: action?.appealAction ?? 'none',
  };
}

interface QuickResponseActionDialogProps {
  action: QuickResponseAction | null;
  category: QuickResponseCategory;
  onSubmit: (action: QuickResponseActionDraft) => void;
  onClose: () => void;
}

export function QuickResponseActionDialog({ action, category, onSubmit, onClose }: QuickResponseActionDialogProps) {
  const { t } = useTranslation();
  const [draft, setDraft] = useState<ActionDraft>(() => actionDraftOf(action));
  const reportCategory = coversCategory(category.ticketTypes, isReportCategory);
  const appealCategory = coversCategory(category.ticketTypes, offersAppealTools);
  const complete = draft.name !== '' && draft.message !== '';

  const submit = () => {
    if (!complete) return;
    onSubmit({
      id: action?.id ?? newSettingsEntryId('action'),
      ...draft,
    });
  };

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-w-2xl" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{action ? t('settings.tickets.editQuickResponse') : t('settings.tickets.addQuickResponse')}</DialogTitle>
        </DialogHeader>

        <div className="space-y-6">
          <div className="space-y-6">
            <div className="space-y-2">
              <Label htmlFor="action-name">{t('settings.tickets.actionName')}</Label>
              <Input
                id="action-name"
                value={draft.name}
                onChange={(event) => {
                  const name = event.target.value;
                  setDraft((current) => ({ ...current, name }));
                }}
                placeholder={t('settings.tickets.actionNamePlaceholder')}
              />
            </div>

            <div className="space-y-2">
              <Label htmlFor="action-message">{t('settings.tickets.responseMessage')}</Label>
              <Textarea
                id="action-message"
                maxLength={QUICK_REPLY_MAX_LENGTH}
                value={draft.message}
                onChange={(event) => {
                  const message = event.target.value;
                  setDraft((current) => ({ ...current, message }));
                }}
                placeholder={t('settings.tickets.responseMessagePlaceholder')}
                className="min-h-[100px]"
              />
            </div>

            <div className="flex items-center gap-2">
              <Switch
                id="close-ticket"
                checked={draft.closeTicket}
                onCheckedChange={(closeTicket) => {
                  setDraft((current) => ({ ...current, closeTicket }));
                }}
              />
              <Label htmlFor="close-ticket">{t('settings.tickets.closeTicketOnResponse')}</Label>
            </div>

            {reportCategory && (
              <div className="flex items-center gap-2">
                <Switch
                  id="show-punishment"
                  checked={draft.showPunishment}
                  onCheckedChange={(showPunishment) => {
                    setDraft((current) => ({ ...current, showPunishment }));
                  }}
                />
                <Label htmlFor="show-punishment">{t('settings.tickets.showPunishmentInterface')}</Label>
              </div>
            )}

            {appealCategory && (
              <div className="space-y-2">
                <Label htmlFor="appeal-decision">{t('settings.tickets.appealDecision')}</Label>
                <Select
                  value={draft.appealAction}
                  onValueChange={(value) => {
                    if (isAppealAction(value)) setDraft((current) => ({ ...current, appealAction: value }));
                  }}
                >
                  <SelectTrigger id="appeal-decision" className="max-w-xs">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {APPEAL_ACTIONS.map((appealAction) => (
                      <SelectItem key={appealAction} value={appealAction}>{t(APPEAL_ACTION_LABEL_KEYS[appealAction])}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
                {draft.appealAction === 'reduce' && (
                  <p className="text-sm text-muted-foreground">{t('settings.tickets.appealReduceDesc')}</p>
                )}
              </div>
            )}
          </div>

          <DialogFooter className="mt-4">
            <Button variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
            <Button onClick={submit} disabled={!complete}>
              {t('common.save')}
            </Button>
          </DialogFooter>
        </div>
      </EditorDialogContent>
    </Dialog>
  );
}

interface QuickResponseCategoryDialogProps {
  category: QuickResponseCategory | null;
  onSubmit: (category: QuickResponseCategoryDraft) => void;
  onClose: () => void;
}

export function QuickResponseCategoryDialog({ category, onSubmit, onClose }: QuickResponseCategoryDialogProps) {
  const { t } = useTranslation();
  const [name, setName] = useState(category?.name ?? '');
  const [ticketTypes, setTicketTypes] = useState<string[]>(category?.ticketTypes ?? []);
  const complete = name !== '' && ticketTypes.length > 0;

  const submit = () => {
    if (!complete) return;
    onSubmit({
      id: category?.id ?? newSettingsEntryId('category'),
      name,
      ticketTypes,
      actions: category?.actions ?? [],
    });
  };

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{category ? t('settings.tickets.editCategory') : t('settings.tickets.addCategory')}</DialogTitle>
        </DialogHeader>

        <div className="space-y-6">
          <div className="space-y-6">
            <div className="space-y-2">
              <Label htmlFor="category-name">{t('settings.tickets.categoryName')}</Label>
              <Input
                id="category-name"
                value={name}
                onChange={(event) => {
                  setName(event.target.value);
                }}
                placeholder={t('settings.tickets.categoryNamePlaceholder')}
              />
            </div>

            <div className="space-y-2">
              <span className="text-sm font-medium">{t('settings.tickets.ticketTypes')}</span>
              <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                {TICKET_CATEGORIES.map((ticketCategory) => (
                  <div key={ticketCategory} className="flex items-center gap-2">
                    <Checkbox
                      id={`quick-response-type-${ticketCategory}`}
                      checked={coversCategory(ticketTypes, (covered) => covered === ticketCategory)}
                      onCheckedChange={(state) => {
                        const checked = state === true;
                        setTicketTypes((current) => (checked
                          ? [...withoutCategory(current, ticketCategory), ticketCategory]
                          : withoutCategory(current, ticketCategory)));
                      }}
                    />
                    <Label htmlFor={`quick-response-type-${ticketCategory}`} className="font-normal">{t(ticketCategoryLabelKey(ticketCategory))}</Label>
                  </div>
                ))}
              </div>
            </div>
          </div>

          <DialogFooter className="mt-4">
            <Button variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
            <Button onClick={submit} disabled={!complete}>
              {t('common.save')}
            </Button>
          </DialogFooter>
        </div>
      </EditorDialogContent>
    </Dialog>
  );
}
