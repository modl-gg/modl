import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { TICKET_FORM_FIELD_TYPES, TICKET_FORM_TYPES, type TicketFormSettings, type TicketFormsConfiguration, type TicketFormType } from '@/features/form/forms';
import FormStructureEditor from './FormStructureEditor';
import { SwitchRow } from '../../layout/SettingFields';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';

const TICKET_DRAG_TYPES = { section: 'ticket-section', field: 'ticket-field' };

const TICKET_FORM_LABEL_KEYS: Record<TicketFormType, string> = {
  bug: 'settings.tickets.bugReport',
  support: 'settings.tickets.supportRequest',
  application: 'settings.tickets.staffApplication',
};

function isTicketFormType(value: string): value is TicketFormType {
  return TICKET_FORM_TYPES.some((type) => type === value);
}

interface TicketFormsEditorProps {
  ticketForms: TicketFormsConfiguration;
  onTicketFormsChange: (update: (forms: TicketFormsConfiguration) => TicketFormsConfiguration) => void;
}

export default function TicketFormsEditor({ ticketForms, onTicketFormsChange }: TicketFormsEditorProps) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const [formType, setFormType] = useState<TicketFormType>('bug');
  const form = ticketForms[formType];

  const updateForm = (update: (current: TicketFormSettings) => TicketFormSettings) => {
    onTicketFormsChange((forms) => ({ ...forms, [formType]: update(forms[formType]) }));
  };

  return (
    <Tabs
      value={formType}
      onValueChange={(value) => {
        if (isTicketFormType(value)) setFormType(value);
      }}
      className="w-full"
    >
      <TabsList>
        {TICKET_FORM_TYPES.map((type) => (
          <TabsTrigger key={type} value={type}>{t(TICKET_FORM_LABEL_KEYS[type])}</TabsTrigger>
        ))}
      </TabsList>

      <TabsContent value={formType} className="mt-6 space-y-8">
        <div className="space-y-4">
          <SwitchRow
            id="ticket-form-require-email"
            label={t('settings.tickets.requireEmailForCreation')}
            checked={form.requireEmail ?? false}
            disabled={!canModify}
            onChange={(checked) => {
              updateForm((current) => ({
                ...current,
                requireEmail: checked,
                requireEmailAuth: checked && (current.requireEmailAuth ?? false),
              }));
            }}
          />
          <SwitchRow
            id="ticket-form-require-email-auth"
            label={t('settings.tickets.requireEmailAuthToAccess')}
            hint={canModify && form.requireEmail !== true ? t('settings.needs.turnOn', { name: t('settings.tickets.requireEmailForCreation') }) : undefined}
            checked={form.requireEmailAuth ?? false}
            disabled={!canModify || form.requireEmail !== true}
            onChange={(checked) => {
              updateForm((current) => ({ ...current, requireEmailAuth: checked }));
            }}
          />
          <SwitchRow
            id="ticket-form-email-notifications"
            label={t('settings.tickets.allowEmailNotifications')}
            checked={form.allowEmailNotifications !== false}
            disabled={!canModify}
            onChange={(checked) => {
              updateForm((current) => ({ ...current, allowEmailNotifications: checked }));
            }}
          />
        </div>

        <FormStructureEditor
          key={formType}
          kind="ticket"
          form={form}
          fieldTypes={TICKET_FORM_FIELD_TYPES}
          defaultType="text"
          dragTypes={TICKET_DRAG_TYPES}
          addSectionLabel={t('settings.tickets.addSection')}
          emptyText={t('settings.tickets.noSectionsYet')}
          onChange={updateForm}
        />
      </TabsContent>
    </Tabs>
  );
}
