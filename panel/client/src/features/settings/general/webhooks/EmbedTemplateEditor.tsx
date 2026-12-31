import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { Field } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { ListGroup } from '@/components/ui/List';
import { TrashSolid } from '@/components/ui/solid-icons';
import { Textarea } from '@/components/ui/Textarea';
import type { WebhookEmbedFieldConfig } from '@/features/settings/general/webhooks/webhook-settings';
import { WEBHOOK_LIMITS } from '@/features/settings/limits';
import { createLocalId } from '@/lib/local-id';
import { ColorInputs } from '../../layout/ColorInputs';
import { SwitchRow } from '../../layout/SettingFields';
import { VariableField } from './VariableField';
import {
  DEFAULT_EMBED_COLOR,
  embedColorHex,
  embedTemplateProblems,
  type EditableEmbedField,
  type EditableEmbedTemplate,
  type EmbedTemplateType,
} from './webhook-draft';

const DESCRIPTION_PLACEHOLDER_VARIABLE = '{{type}}';

const FIELD_VALUE_PLACEHOLDER = '#{{id}}';

interface EmbedFieldEditorProps {
  field: EditableEmbedField;
  nameMissing: boolean;
  valueMissing: boolean;
  templateType: EmbedTemplateType;
  onChange: (updates: Partial<WebhookEmbedFieldConfig>) => void;
  onRemove: () => void;
}

function EmbedFieldEditor({ field, nameMissing, valueMissing, templateType, onChange, onRemove }: EmbedFieldEditorProps) {
  const { t } = useTranslation();

  return (
    <div className="space-y-3 py-4">
      <div className="grid gap-3 sm:grid-cols-2">
        <VariableField
          label={t('settings.webhook.fieldName')}
          error={nameMissing ? t('settings.webhook.fieldNameRequired') : null}
          value={field.name}
          maxLength={WEBHOOK_LIMITS.fieldNameLength}
          templateType={templateType}
          onChange={(name) => { onChange({ name }); }}
        >
          {(control) => (
            <Input
              {...control}
              value={field.name}
              maxLength={WEBHOOK_LIMITS.fieldNameLength}
              onChange={(event) => { onChange({ name: event.target.value }); }}
              placeholder={t('settings.webhook.fieldNamePlaceholder')}
            />
          )}
        </VariableField>
        <VariableField
          label={t('settings.webhook.fieldValue')}
          error={valueMissing ? t('settings.webhook.fieldValueRequired') : null}
          value={field.value}
          maxLength={WEBHOOK_LIMITS.fieldValueLength}
          templateType={templateType}
          onChange={(value) => { onChange({ value }); }}
        >
          {(control) => (
            <Input
              {...control}
              value={field.value}
              maxLength={WEBHOOK_LIMITS.fieldValueLength}
              onChange={(event) => { onChange({ value: event.target.value }); }}
              placeholder={FIELD_VALUE_PLACEHOLDER}
            />
          )}
        </VariableField>
      </div>
      <div className="flex items-center gap-3">
        <div className="flex-1">
          <SwitchRow id={`inline-${field.key}`} label={t('settings.webhook.inline')} checked={field.inline} onChange={(inline) => { onChange({ inline }); }} />
        </div>
        <IconAction variant="secondary" icon={TrashSolid} label={t('settings.webhook.removeField')} destructive onClick={onRemove} />
      </div>
    </div>
  );
}

interface EmbedTemplateEditorProps {
  template: EditableEmbedTemplate;
  templateType: EmbedTemplateType;
  onChange: (update: (template: EditableEmbedTemplate) => EditableEmbedTemplate) => void;
}

export function EmbedTemplateEditor({ template, templateType, onChange }: EmbedTemplateEditorProps) {
  const { t } = useTranslation();
  const problems = embedTemplateProblems(template);

  const change = (updates: Partial<EditableEmbedTemplate>) => {
    onChange((current) => ({ ...current, ...updates }));
  };

  const changeFields = (update: (fields: readonly EditableEmbedField[]) => EditableEmbedField[]) => {
    onChange((current) => ({ ...current, fields: update(current.fields) }));
  };

  const addField = () => {
    changeFields((fields) => [...fields, { key: createLocalId('embed-field'), name: '', value: '', inline: true }]);
  };

  return (
    <div className="space-y-6">
      <VariableField
        label={t('settings.webhook.embedTitle')}
        value={template.title}
        maxLength={WEBHOOK_LIMITS.embedTitleLength}
        templateType={templateType}
        onChange={(title) => { change({ title }); }}
      >
        {(control) => (
          <Input
            {...control}
            value={template.title}
            maxLength={WEBHOOK_LIMITS.embedTitleLength}
            onChange={(event) => { change({ title: event.target.value }); }}
            placeholder={t('settings.webhook.embedTitlePlaceholder')}
          />
        )}
      </VariableField>
      <VariableField
        label={t('settings.webhook.embedDescription')}
        value={template.description}
        maxLength={WEBHOOK_LIMITS.embedDescriptionLength}
        templateType={templateType}
        onChange={(description) => { change({ description }); }}
      >
        {(control) => (
          <Textarea
            {...control}
            value={template.description}
            maxLength={WEBHOOK_LIMITS.embedDescriptionLength}
            onChange={(event) => { change({ description: event.target.value }); }}
            placeholder={t('settings.webhook.embedDescriptionPlaceholder', { variable: DESCRIPTION_PLACEHOLDER_VARIABLE })}
            rows={3}
          />
        )}
      </VariableField>
      <Field
        layout="row"
        label={t('settings.webhook.embedColor')}
        error={problems?.color === true ? t('settings.webhook.embedColorInvalid') : null}
      >
        {(control) => (
          <ColorInputs
            control={control}
            label={t('settings.webhook.embedColor')}
            value={template.color}
            swatch={embedColorHex(template.color) ?? DEFAULT_EMBED_COLOR}
            placeholder={DEFAULT_EMBED_COLOR}
            disabled={false}
            onChange={(color) => { change({ color }); }}
          />
        )}
      </Field>
      <ListGroup
        title={t('settings.webhook.fields')}
        count={template.fields.length}
        actions={(
          <IconAction
            variant="secondary"
            icon={Plus}
            label={t('settings.webhook.addField')}
            lockedReason={template.fields.length >= WEBHOOK_LIMITS.embedFields ? t('settings.needs.limit', { max: WEBHOOK_LIMITS.embedFields }) : undefined}
            onClick={addField}
          />
        )}
      >
        <div className="divide-y">
          {template.fields.map((field) => {
            const fieldProblems = problems?.fields.get(field.key);
            return (
              <EmbedFieldEditor
                key={field.key}
                field={field}
                nameMissing={fieldProblems?.name ?? false}
                valueMissing={fieldProblems?.value ?? false}
                templateType={templateType}
                onChange={(updates) => { changeFields((fields) => fields.map((other) => (other.key === field.key ? { ...other, ...updates } : other))); }}
                onRemove={() => { changeFields((fields) => fields.filter((other) => other.key !== field.key)); }}
              />
            );
          })}
        </div>
      </ListGroup>
    </div>
  );
}
