import { DEFAULT_EMBED_COLOR, embedColorHex, type EditableEmbedField, type EditableEmbedTemplate, type EmbedTemplateType } from './webhook-draft';
import { useTemplateExamples } from './template-examples';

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

export const EmbedPreview = ({ template, templateType }: EmbedPreviewProps) => {
  const examples = useTemplateExamples(templateType);
  const rows = groupPreviewRows(template.fields);

  return (
    <div className="rounded-lg bg-[#2f3136] p-4">
      <div className="rounded border-l-4 bg-[#36393f] p-4 wrap-anywhere" style={{ borderLeftColor: embedColorHex(template.color) ?? DEFAULT_EMBED_COLOR }}>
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
