import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Switch } from '@/components/ui/Switch';
import { FORM_DESCRIPTION_MAX_LENGTH, FORM_SECTION_TITLE_MAX_LENGTH, type FormSection } from '@/features/form/forms';
import { newSettingsEntryId } from '@/features/settings/tickets/settings-ids';

interface FormSectionDialogProps {
  section: FormSection | null;
  onSubmit: (section: FormSection) => void;
  onClose: () => void;
}

export default function FormSectionDialog({ section, onSubmit, onClose }: FormSectionDialogProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  const [title, setTitle] = useState(section?.title ?? '');
  const [sectionDescription, setSectionDescription] = useState(section?.description ?? '');
  const [hideByDefault, setHideByDefault] = useState(section?.hideByDefault ?? false);

  const submit = () => {
    const trimmedTitle = title.trim();
    if (trimmedTitle === '') return;
    onSubmit({
      ...section,
      id: section?.id ?? newSettingsEntryId('section'),
      title: trimmedTitle,
      description: sectionDescription.trim() || undefined,
      order: section?.order ?? 0,
      hideByDefault,
    });
  };

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) onClose();
    }}>
      <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{section ? t('settings.tickets.editSection') : t('settings.tickets.addSection')}</DialogTitle>
        </DialogHeader>

        <div className="space-y-4">
          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-title`}>{t('settings.tickets.sectionTitle')}</Label>
            <Input
              id={`${fieldId}-title`}
              maxLength={FORM_SECTION_TITLE_MAX_LENGTH}
              placeholder={t('settings.appealFormEditor.sectionTitlePlaceholder')}
              value={title}
              onChange={(event) => {
                setTitle(event.target.value);
              }}
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-description`}>{t('settings.tickets.descriptionOptional')}</Label>
            <Input
              id={`${fieldId}-description`}
              maxLength={FORM_DESCRIPTION_MAX_LENGTH}
              placeholder={t('settings.appealFormEditor.sectionDescriptionPlaceholder')}
              value={sectionDescription}
              onChange={(event) => {
                setSectionDescription(event.target.value);
              }}
            />
          </div>

          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <Switch id={`${fieldId}-hidden`} checked={hideByDefault} onCheckedChange={setHideByDefault} />
              <Label htmlFor={`${fieldId}-hidden`}>{t('settings.appealFormEditor.hideByDefault')}</Label>
            </div>
            <p className="text-sm text-muted-foreground">{t('settings.tickets.hideByDefaultDesc')}</p>
          </div>
        </div>

        <DialogFooter>
          <Button variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
          <Button onClick={submit} disabled={title.trim() === ''}>
            {t('common.save')}
          </Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}
