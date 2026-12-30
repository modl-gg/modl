import { useId, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Field, type FieldControlProps } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Textarea } from '@/components/ui/Textarea';
import { Switch } from '@/components/ui/Switch';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Popover';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import type { WebhookEmbedFieldConfig } from '@/features/settings/general/webhooks/webhook-settings';
import { WEBHOOK_LIMITS } from '@/features/settings/limits';
import { createLocalId } from '@/lib/local-id';
import {
  embedColorHex,
  type EditableEmbedField,
  type EditableEmbedTemplate,
  type EmbedTemplateProblems,
  type EmbedTemplateType,
} from './webhook-draft';

const TEMPLATE_VARIABLES: Record<EmbedTemplateType, readonly string[]> = {
  newTickets: ['id', 'type', 'title', 'priority', 'category', 'submittedBy', 'ticketUrl', 'panelUrl'],
  newPunishments: ['id', 'playerName', 'playerUuid', 'type', 'severity', 'reason', 'duration', 'issuer', 'ticketId', 'playerUrl', 'panelUrl'],
  auditLogs: ['user', 'action', 'target', 'details', 'auditUrl', 'panelUrl'],
};

const SAMPLE_PANEL_URL = 'https://panel.example.com';
const SAMPLE_PLAYER_NAME = 'Griefer123';
const SAMPLE_PLAYER_UUID = '069a79f4-44e9-4726-a5be-fca90e38aaf5';

function useTemplateExamples(templateType: EmbedTemplateType): Readonly<Record<string, string>> {
  const { t } = useTranslation();
  const ticketType = t('settings.webhook.sample.ticketType');
  const punishmentType = t('settings.webhook.sample.punishmentType');
  switch (templateType) {
    case 'newTickets':
      return {
        id: 'SUPPORT-123456',
        type: ticketType,
        title: t('settings.webhook.sample.ticketTitle'),
        priority: 'HIGH',
        category: ticketType,
        submittedBy: 'PlayerName',
        ticketUrl: `${SAMPLE_PANEL_URL}/panel/tickets/SUPPORT-123456`,
        panelUrl: SAMPLE_PANEL_URL,
      };
    case 'newPunishments':
      return {
        id: 'PUN-789012',
        playerName: SAMPLE_PLAYER_NAME,
        type: punishmentType,
        severity: 'regular',
        reason: t('settings.webhook.sample.punishmentReason'),
        duration: '7d',
        issuer: 'ModeratorName',
        ticketId: 'REPORT-456789',
        playerUuid: SAMPLE_PLAYER_UUID,
        playerUrl: `${SAMPLE_PANEL_URL}/panel/player/${SAMPLE_PLAYER_UUID}`,
        panelUrl: SAMPLE_PANEL_URL,
      };
    case 'auditLogs':
      return {
        user: 'AdminName',
        action: t('settings.webhook.sample.auditAction', { type: punishmentType, player: SAMPLE_PLAYER_NAME }),
        target: SAMPLE_PLAYER_NAME,
        details: punishmentType,
        auditUrl: `${SAMPLE_PANEL_URL}/panel/audit`,
        panelUrl: SAMPLE_PANEL_URL,
      };
  }
}

const PRESET_COLORS = [
  '#3498db',
  '#e74c3c',
  '#f39c12',
  '#2ecc71',
  '#9b59b6',
  '#1abc9c',
  '#34495e',
  '#e67e22',
  '#e91e63',
  '#607d8b',
];

const DEFAULT_EMBED_COLOR = '#3498db';

const DESCRIPTION_PLACEHOLDER_VARIABLE = '{{type}}';

const FIELD_VALUE_PLACEHOLDER = '#{{id}}';

const TEMPLATE_VARIABLE_PATTERN = /\{\{(\w+)\}\}/g;

function replaceVariablesForPreview(text: string, examples: Readonly<Record<string, string>>): string {
  return text.replace(TEMPLATE_VARIABLE_PATTERN, (match: string, key: string) => examples[key] ?? match);
}

function groupPreviewRows(fields: readonly EditableEmbedField[]): EditableEmbedField[][] {
  const rows: EditableEmbedField[][] = [];
  let index = 0;
  while (index < fields.length) {
    const inlineRun: EditableEmbedField[] = [];
    while (inlineRun.length < 3) {
      const field = fields[index + inlineRun.length];
      if (!field?.inline) break;
      inlineRun.push(field);
    }
    if (inlineRun.length >= 2) {
      rows.push(inlineRun);
      index += inlineRun.length;
    } else {
      const field = fields[index];
      if (field) rows.push([field]);
      index += 1;
    }
  }
  return rows;
}

interface VariableHelperProps {
  templateType: EmbedTemplateType;
  disabled: boolean;
  onInsert: (variable: string) => void;
}

const VariableHelper = ({ templateType, disabled, onInsert }: VariableHelperProps) => {
  const { t } = useTranslation();
  const examples = useTemplateExamples(templateType);

  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button variant="ghost" size="sm" className="h-7 px-2 text-xs" disabled={disabled}>
          {t('settings.webhook.variables')}
        </Button>
      </PopoverTrigger>
      <PopoverContent className="w-80">
        <div className="space-y-2">
          <div className="grid gap-1">
            {TEMPLATE_VARIABLES[templateType].map(variable => (
              <Button
                key={variable}
                variant="ghost"
                size="sm"
                className="justify-start h-auto p-2 whitespace-normal text-left"
                onClick={() => onInsert(`{{${variable}}}`)}
                disabled={disabled}
              >
                <div className="flex min-w-0 flex-col items-start gap-0.5">
                  <code className="text-xs font-mono">{`{{${variable}}}`}</code>
                  <span className="text-xs text-muted-foreground break-all">
                    {t('settings.webhook.example', { value: examples[variable] })}
                  </span>
                </div>
              </Button>
            ))}
          </div>
        </div>
      </PopoverContent>
    </Popover>
  );
};

interface VariableFieldProps {
  label: string;
  error?: string | null;
  value: string;
  maxLength: number;
  templateType: EmbedTemplateType;
  disabled: boolean;
  onChange: (value: string) => void;
  children: (control: FieldControlProps) => ReactNode;
}

function VariableField({ label, error = null, value, maxLength, templateType, disabled, onChange, children }: VariableFieldProps) {
  const id = useId();
  const errorId = `${id}-error`;

  const insert = (variable: string) => {
    const extended = value + variable;
    if (extended.length <= maxLength) onChange(extended);
  };

  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between gap-2">
        <Label htmlFor={id}>{label}</Label>
        <VariableHelper templateType={templateType} disabled={disabled} onInsert={insert} />
      </div>
      {children({ id, 'aria-describedby': error === null ? undefined : errorId, 'aria-invalid': error !== null })}
      {error !== null && <p id={errorId} className="text-sm font-medium text-destructive-text">{error}</p>}
    </div>
  );
}

interface ColorPickerProps {
  control: FieldControlProps;
  value: string;
  disabled: boolean;
  onChange: (color: string) => void;
  colorLabel: (color: string) => string;
}

const ColorPicker = ({ control, value, disabled, onChange, colorLabel }: ColorPickerProps) => (
  <div className="flex items-center gap-2">
    <input
      type="color"
      value={embedColorHex(value) ?? DEFAULT_EMBED_COLOR}
      onChange={(e) => onChange(e.target.value)}
      disabled={disabled}
      className="w-8 h-8 rounded border border-border cursor-pointer disabled:cursor-not-allowed"
      aria-label={colorLabel(value)}
    />
    <Input
      {...control}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      placeholder={DEFAULT_EMBED_COLOR}
      disabled={disabled}
      className="w-24"
    />
    <div className="flex gap-1">
      {PRESET_COLORS.map(color => (
        <button
          key={color}
          type="button"
          className="w-6 h-6 rounded border border-border cursor-pointer hover:scale-110 transition-transform disabled:cursor-not-allowed"
          style={{ backgroundColor: color }}
          onClick={() => onChange(color)}
          disabled={disabled}
          aria-label={colorLabel(color)}
        />
      ))}
    </div>
  </div>
);

interface PreviewFieldProps {
  field: EditableEmbedField;
  examples: Readonly<Record<string, string>>;
  className: string;
}

const PreviewField = ({ field, examples, className }: PreviewFieldProps) => (
  <div className={className}>
    <div className="text-white font-medium text-xs mb-1">
      {replaceVariablesForPreview(field.name, examples)}
    </div>
    <div className="text-[#dcddde] text-xs">
      {replaceVariablesForPreview(field.value, examples)}
    </div>
  </div>
);

interface EmbedPreviewProps {
  template: EditableEmbedTemplate;
  templateType: EmbedTemplateType;
}

const EmbedPreview = ({ template, templateType }: EmbedPreviewProps) => {
  const examples = useTemplateExamples(templateType);
  const rows = groupPreviewRows(template.fields);

  return (
    <div className="bg-[#2f3136] p-4 rounded-lg w-full max-w-md mx-auto">
      <div className="bg-[#36393f] rounded-lg p-4 border-l-4 w-full max-w-[432px]" style={{ borderLeftColor: embedColorHex(template.color) ?? DEFAULT_EMBED_COLOR }}>
        {template.title && (
          <div className="text-white font-semibold text-sm mb-1">
            {replaceVariablesForPreview(template.title, examples)}
          </div>
        )}
        {template.description && (
          <div className="text-[#dcddde] text-sm mb-3">
            {replaceVariablesForPreview(template.description, examples)}
          </div>
        )}
        {rows.length > 0 && (
          <div className="space-y-2">
            {rows.map((row) => {
              const [first] = row;
              if (!first) return null;
              if (row.length === 1) {
                return (
                  <PreviewField key={first.key} field={first} examples={examples} className={first.inline ? "flex-1" : "block"} />
                );
              }
              return (
                <div key={first.key} className={row.length === 3 ? "flex gap-2" : "flex gap-4"}>
                  {row.map((field) => (
                    <PreviewField key={field.key} field={field} examples={examples} className="flex-1" />
                  ))}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};

interface EmbedFieldEditorProps {
  field: EditableEmbedField;
  position: number;
  nameMissing: boolean;
  valueMissing: boolean;
  templateType: EmbedTemplateType;
  disabled: boolean;
  onChange: (updates: Partial<WebhookEmbedFieldConfig>) => void;
  onRemove: () => void;
}

function EmbedFieldEditor({ field, position, nameMissing, valueMissing, templateType, disabled, onChange, onRemove }: EmbedFieldEditorProps) {
  const { t } = useTranslation();

  return (
    <div className="space-y-3 rounded-md border p-3">
      <div className="flex items-center justify-between gap-2">
        <span className="text-sm font-medium">{t('settings.webhook.fieldN', { n: position })}</span>
        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2">
            <Switch
              id={`inline-${field.key}`}
              checked={field.inline}
              onCheckedChange={(inline) => { onChange({ inline }); }}
              disabled={disabled}
            />
            <Label htmlFor={`inline-${field.key}`}>{t('settings.webhook.inline')}</Label>
          </div>
          <Button
            variant="ghost"
            size="icon"
            onClick={onRemove}
            disabled={disabled}
            className="h-8 w-8 text-muted-foreground hover:text-destructive-text"
            aria-label={t('settings.webhook.removeField')}
            title={t('settings.webhook.removeField')}
          >
            <Trash2 className="h-4 w-4" />
          </Button>
        </div>
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        <VariableField
          label={t('settings.webhook.fieldName')}
          error={nameMissing ? t('settings.webhook.fieldNameRequired') : null}
          value={field.name}
          maxLength={WEBHOOK_LIMITS.fieldNameLength}
          templateType={templateType}
          disabled={disabled}
          onChange={(name) => { onChange({ name }); }}
        >
          {(control) => (
            <Input
              {...control}
              value={field.name}
              maxLength={WEBHOOK_LIMITS.fieldNameLength}
              onChange={(event) => { onChange({ name: event.target.value }); }}
              placeholder={t('settings.webhook.fieldNamePlaceholder')}
              disabled={disabled}
            />
          )}
        </VariableField>
        <VariableField
          label={t('settings.webhook.fieldValue')}
          error={valueMissing ? t('settings.webhook.fieldValueRequired') : null}
          value={field.value}
          maxLength={WEBHOOK_LIMITS.fieldValueLength}
          templateType={templateType}
          disabled={disabled}
          onChange={(value) => { onChange({ value }); }}
        >
          {(control) => (
            <Input
              {...control}
              value={field.value}
              maxLength={WEBHOOK_LIMITS.fieldValueLength}
              onChange={(event) => { onChange({ value: event.target.value }); }}
              placeholder={FIELD_VALUE_PLACEHOLDER}
              disabled={disabled}
            />
          )}
        </VariableField>
      </div>
    </div>
  );
}

function initialTab(problems: EmbedTemplateProblems | null): 'basic' | 'fields' {
  return problems !== null && !problems.color ? 'fields' : 'basic';
}

interface EmbedTemplateEditorProps {
  template: EditableEmbedTemplate;
  templateType: EmbedTemplateType;
  problems: EmbedTemplateProblems | null;
  onChange: (template: EditableEmbedTemplate) => void;
  disabled?: boolean;
}

export default function EmbedTemplateEditor({ template, templateType, problems, onChange, disabled = false }: EmbedTemplateEditorProps) {
  const { t } = useTranslation();

  const updateTemplate = (updates: Partial<EditableEmbedTemplate>) => {
    onChange({ ...template, ...updates });
  };

  const addField = () => {
    const newField: EditableEmbedField = { key: createLocalId('embed-field'), name: '', value: '', inline: true };
    updateTemplate({ fields: [...template.fields, newField] });
  };

  const updateField = (fieldKey: string, updates: Partial<WebhookEmbedFieldConfig>) => {
    updateTemplate({ fields: template.fields.map((field) => (field.key === fieldKey ? { ...field, ...updates } : field)) });
  };

  const removeField = (fieldKey: string) => {
    updateTemplate({ fields: template.fields.filter((field) => field.key !== fieldKey) });
  };

  const full = template.fields.length >= WEBHOOK_LIMITS.embedFields;

  return (
    <Tabs defaultValue={initialTab(problems)}>
      <TabsList>
        <TabsTrigger value="basic">{t('settings.webhook.basicSettings')}</TabsTrigger>
        <TabsTrigger value="fields">{t('settings.webhook.fields')}</TabsTrigger>
        <TabsTrigger value="preview">{t('settings.webhook.preview')}</TabsTrigger>
      </TabsList>

      <TabsContent value="basic" className="space-y-4 pt-2">
        <VariableField
          label={t('settings.webhook.embedTitle')}
          value={template.title}
          maxLength={WEBHOOK_LIMITS.embedTitleLength}
          templateType={templateType}
          disabled={disabled}
          onChange={(title) => { updateTemplate({ title }); }}
        >
          {(control) => (
            <Input
              {...control}
              value={template.title}
              maxLength={WEBHOOK_LIMITS.embedTitleLength}
              onChange={(event) => { updateTemplate({ title: event.target.value }); }}
              placeholder={t('settings.webhook.embedTitlePlaceholder')}
              disabled={disabled}
            />
          )}
        </VariableField>

        <VariableField
          label={t('settings.webhook.embedDescription')}
          value={template.description}
          maxLength={WEBHOOK_LIMITS.embedDescriptionLength}
          templateType={templateType}
          disabled={disabled}
          onChange={(description) => { updateTemplate({ description }); }}
        >
          {(control) => (
            <Textarea
              {...control}
              value={template.description}
              maxLength={WEBHOOK_LIMITS.embedDescriptionLength}
              onChange={(event) => { updateTemplate({ description: event.target.value }); }}
              placeholder={t('settings.webhook.embedDescriptionPlaceholder', { variable: DESCRIPTION_PLACEHOLDER_VARIABLE })}
              rows={3}
              disabled={disabled}
            />
          )}
        </VariableField>

        <Field
          label={t('settings.webhook.embedColor')}
          error={problems?.color === true ? t('settings.webhook.embedColorInvalid') : null}
        >
          {(control) => (
            <ColorPicker
              control={control}
              value={template.color}
              disabled={disabled}
              onChange={(color) => { updateTemplate({ color }); }}
              colorLabel={(color) => t('settings.webhook.useColor', { color })}
            />
          )}
        </Field>
      </TabsContent>

      <TabsContent value="fields" className="space-y-3 pt-2">
        {template.fields.length === 0 && (
          <p className="py-8 text-center text-sm text-muted-foreground">{t('settings.webhook.noFieldsConfigured')}</p>
        )}
        {template.fields.map((field, index) => {
          const fieldProblems = problems?.fields.get(field.key);
          return (
            <EmbedFieldEditor
              key={field.key}
              field={field}
              position={index + 1}
              nameMissing={fieldProblems?.name ?? false}
              valueMissing={fieldProblems?.value ?? false}
              templateType={templateType}
              disabled={disabled}
              onChange={(updates) => { updateField(field.key, updates); }}
              onRemove={() => { removeField(field.key); }}
            />
          );
        })}
        <div className="flex flex-wrap items-center gap-3">
          <Button variant="secondary" size="sm" onClick={addField} disabled={disabled || full}>
            {t('settings.webhook.addField')}
          </Button>
          {full && <p className="text-label text-muted-foreground">{t('settings.needs.limit', { max: WEBHOOK_LIMITS.embedFields })}</p>}
        </div>
      </TabsContent>

      <TabsContent value="preview" className="pt-2">
        <EmbedPreview template={template} templateType={templateType} />
      </TabsContent>
    </Tabs>
  );
}
