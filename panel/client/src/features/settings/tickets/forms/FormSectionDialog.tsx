import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ActionForm } from '@/components/ui/ActionForm';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { FORM_DESCRIPTION_MAX_LENGTH, FORM_SECTION_TITLE_MAX_LENGTH, type FormSection } from '@/features/form/forms';
import { newSettingsEntryId } from '@/features/settings/tickets/settings-ids';
import { SwitchRow } from '../../layout/SettingFields';

interface FormSectionDialogProps {
  section: FormSection | null;
  onSubmit: (section: FormSection) => void;
  onClose: () => void;
}

export default function FormSectionDialog({ section, onSubmit, onClose }: FormSectionDialogProps) {
  const { t } = useTranslation();
  const [title, setTitle] = useState(section?.title ?? '');
  const [sectionDescription, setSectionDescription] = useState(section?.description ?? '');
  const [hideByDefault, setHideByDefault] = useState(section?.hideByDefault ?? false);

  const complete = title.trim() !== '';

  const submit = () => {
    onSubmit({
      ...section,
      id: section?.id ?? newSettingsEntryId('section'),
      title: title.trim(),
      description: sectionDescription.trim() || undefined,
      order: section?.order ?? 0,
      hideByDefault,
    });
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <EditorDialogContent className="max-w-md" aria-describedby={undefined}>
        <ActionForm action={{ canSubmit: complete, submit }} className="space-y-5">
          <DialogHeader>
            <DialogTitle>{t(section === null ? 'settings.tickets.addSection' : 'settings.tickets.editSection')}</DialogTitle>
          </DialogHeader>
          <Field label={t('settings.tickets.sectionTitle')}>
            {(control) => (
              <Input {...control} maxLength={FORM_SECTION_TITLE_MAX_LENGTH} value={title} onChange={(event) => { setTitle(event.target.value); }} />
            )}
          </Field>
          <Field label={t('settings.tickets.descriptionOptional')}>
            {(control) => (
              <Input {...control} maxLength={FORM_DESCRIPTION_MAX_LENGTH} value={sectionDescription} onChange={(event) => { setSectionDescription(event.target.value); }} />
            )}
          </Field>
          <SwitchRow
            id="form-section-hidden"
            label={t('settings.tickets.hideByDefault')}
            hint={t('settings.tickets.hideByDefaultDesc')}
            checked={hideByDefault}
            onChange={setHideByDefault}
          />
          <DialogFooter>
            <Button type="button" variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
            <Button type="submit" disabled={!complete}>{t('common.save')}</Button>
          </DialogFooter>
        </ActionForm>
      </EditorDialogContent>
    </Dialog>
  );
}
