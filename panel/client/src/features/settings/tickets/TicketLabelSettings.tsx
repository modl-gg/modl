import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { DEFAULT_LABEL_COLOR, LabelChip } from '@/features/ticket/LabelChip';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import type { TicketLabel } from '@/features/ticket/ticket-settings';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { optionalField } from '@/lib/defined-fields';
import { cn } from '@/lib/utils';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { newSettingsEntryId } from '@/features/settings/tickets/settings-ids';
import { TICKET_LABEL_LIMITS } from '@/features/settings/limits';

const LABEL_COLOR_PRESETS = [
  '#d73a4a',
  '#e99695',
  '#0969da',
  '#1f6feb',
  '#8250df',
  '#a371f7',
  '#238636',
  '#3fb950',
  '#f9c513',
  '#d29922',
  '#6e7781',
  '#ffffff',
];

interface LabelDraft {
  name: string;
  color: string;
  description: string;
}

function sameLabelName(left: string, right: string): boolean {
  return left.trim().toLowerCase() === right.trim().toLowerCase();
}

function namesAnotherLabel(name: string, labels: readonly TicketLabel[], editedId: string | null): boolean {
  return labels.some((existing) => existing.id !== editedId && sameLabelName(existing.name, name));
}

const EMPTY_LABEL_DRAFT: LabelDraft = { name: '', color: DEFAULT_LABEL_COLOR, description: '' };

function labelOf(id: string, draft: LabelDraft): TicketLabel {
  return {
    id,
    name: draft.name.trim(),
    color: draft.color,
    ...optionalField('description', draft.description.trim() || undefined),
  };
}

function draftOf(label: TicketLabel): LabelDraft {
  return { name: label.name, color: label.color, description: label.description ?? '' };
}

function LabelColorPicker({ color, onChange }: { color: string; onChange: (color: string) => void }) {
  const { t } = useTranslation();

  return (
    <div role="group" aria-label={t('settings.tickets.labelColor')} className="flex flex-wrap items-center gap-1.5">
      {LABEL_COLOR_PRESETS.map((preset) => (
        <button
          key={preset}
          type="button"
          aria-label={preset}
          aria-pressed={preset === color}
          className={cn(
            'h-6 w-6 rounded-full border focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2',
            preset === color && 'ring-2 ring-primary ring-offset-2 ring-offset-background',
          )}
          style={{ backgroundColor: preset }}
          onClick={() => {
            onChange(preset);
          }}
        />
      ))}
      <input
        type="color"
        value={color}
        aria-label={t('settings.tickets.customColor')}
        onChange={(event) => {
          onChange(event.target.value);
        }}
        className="h-6 w-8 cursor-pointer rounded border bg-transparent"
      />
    </div>
  );
}

interface LabelEditor {
  label: TicketLabel | null;
}

interface LabelDialogProps {
  label: TicketLabel | null;
  labels: readonly TicketLabel[];
  onSubmit: (draft: LabelDraft) => void;
  onClose: () => void;
}

function LabelDialog({ label, labels, onSubmit, onClose }: LabelDialogProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  const [draft, setDraft] = useState<LabelDraft>(() => (label === null ? EMPTY_LABEL_DRAFT : draftOf(label)));
  const valid = draft.name.trim() !== '' && !namesAnotherLabel(draft.name, labels, label?.id ?? null);

  const update = (change: Partial<LabelDraft>) => {
    setDraft((current) => ({ ...current, ...change }));
  };

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{label === null ? t('settings.tickets.addLabel') : t('settings.tickets.editLabel')}</DialogTitle>
        </DialogHeader>
        <form
          id={`${fieldId}-form`}
          className="space-y-6"
          onSubmit={(event) => {
            event.preventDefault();
            if (valid) onSubmit(draft);
          }}
        >
          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-name`}>{t('settings.tickets.name')}</Label>
            <Input
              id={`${fieldId}-name`}
              maxLength={TICKET_LABEL_LIMITS.nameLength}
              value={draft.name}
              placeholder={t('settings.tickets.labelNamePlaceholder')}
              onChange={(event) => {
                update({ name: event.target.value });
              }}
            />
          </div>
          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-description`}>{t('settings.tickets.descriptionOptional')}</Label>
            <Input
              id={`${fieldId}-description`}
              maxLength={TICKET_LABEL_LIMITS.descriptionLength}
              value={draft.description}
              onChange={(event) => {
                update({ description: event.target.value });
              }}
            />
          </div>
          <div className="space-y-2">
            <span className="text-sm font-medium">{t('settings.tickets.labelColor')}</span>
            <LabelColorPicker
              color={draft.color}
              onChange={(color) => {
                update({ color });
              }}
            />
          </div>
        </form>
        <DialogFooter className="mt-4">
          <Button type="button" variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
          <Button type="submit" form={`${fieldId}-form`} disabled={!valid}>{t('common.save')}</Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}

interface TicketLabelSettingsProps {
  labels: TicketLabel[];
  onLabelsChange: (update: (labels: TicketLabel[]) => TicketLabel[]) => void;
}

export default function TicketLabelSettings({ labels, onLabelsChange }: TicketLabelSettingsProps) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const [editor, setEditor] = useState<LabelEditor | null>(null);
  const confirmation = useConfirmation();

  const submit = (label: TicketLabel | null, draft: LabelDraft) => {
    const edited = labelOf(label?.id ?? newSettingsEntryId('label'), draft);
    onLabelsChange((current) => (label === null
      ? [...current, edited]
      : current.map((candidate) => (candidate.id === edited.id ? edited : candidate))));
    setEditor(null);
  };

  const deleteLabel = async (label: TicketLabel) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.tickets.deleteLabelTitle'),
      description: t('settings.tickets.deleteLabelConfirm', { name: label.name }),
      action: t('common.delete'),
      destructive: true,
    });
    if (confirmed) onLabelsChange((current) => current.filter((candidate) => candidate.id !== label.id));
  };

  return (
    <div>
      <SettingsPageAction>
        <SettingsPageActionButton
          icon={Plus}
          label={t('settings.tickets.addLabel')}
          lockedReason={labels.length >= TICKET_LABEL_LIMITS.labels ? t('settings.needs.limit', { max: TICKET_LABEL_LIMITS.labels }) : undefined}
          onClick={() => { setEditor({ label: null }); }}
        />
      </SettingsPageAction>
      {labels.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">{t('settings.tickets.noLabels')}</p>
      ) : (
        <ListGroup title={t('settings.pages.labels')} count={labels.length}>
          <ListRows>
            {labels.map((label) => {
              const edit = () => { setEditor({ label }); };
              return (
                <ListRow
                  key={label.id}
                  title={<LabelChip name={label.name} color={label.color} />}
                  description={label.description}
                  onOpen={canModify ? edit : undefined}
                  actions={canModify && (
                    <>
                      <IconAction variant="secondary" icon={PencilSolid} label={t('settings.tickets.editLabel')} onClick={edit} />
                      <IconAction variant="secondary" icon={TrashSolid} label={t('settings.tickets.deleteLabelTitle')} destructive onClick={() => { void deleteLabel(label); }} />
                    </>
                  )}
                />
              );
            })}
          </ListRows>
        </ListGroup>
      )}

      {editor !== null && (
        <LabelDialog
          label={editor.label}
          labels={labels}
          onSubmit={(draft) => {
            submit(editor.label, draft);
          }}
          onClose={() => {
            setEditor(null);
          }}
        />
      )}

      {confirmation.dialog}
    </div>
  );
}
