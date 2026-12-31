import { useId, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import type { FieldControlProps } from '@/components/ui/Field';
import { Label } from '@/components/ui/Label';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Popover';
import { TEMPLATE_VARIABLES, useTemplateExamples } from './template-examples';
import type { EmbedTemplateType } from './webhook-draft';

interface VariableHelperProps {
  templateType: EmbedTemplateType;
  onInsert: (variable: string) => void;
}

const VariableHelper = ({ templateType, onInsert }: VariableHelperProps) => {
  const { t } = useTranslation();
  const examples = useTemplateExamples(templateType);

  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button variant="ghost" size="sm" className="-mr-2 h-7 px-2 text-label text-muted-foreground">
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
  onChange: (value: string) => void;
  children: (control: FieldControlProps) => ReactNode;
}

export function VariableField({ label, error = null, value, maxLength, templateType, onChange, children }: VariableFieldProps) {
  const id = useId();
  const errorId = `${id}-error`;

  const insert = (variable: string) => {
    const extended = value + variable;
    if (extended.length <= maxLength) onChange(extended);
  };

  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between gap-2">
        <Label htmlFor={id} className="text-sm leading-snug">{label}</Label>
        <VariableHelper templateType={templateType} onInsert={insert} />
      </div>
      {children({ id, 'aria-describedby': error === null ? undefined : errorId, 'aria-invalid': error !== null })}
      {error !== null && <p id={errorId} className="text-sm font-medium text-destructive-text">{error}</p>}
    </div>
  );
}
