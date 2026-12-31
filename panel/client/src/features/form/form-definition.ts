import { z } from '@/lib/zod.ts';

const optionalText = z.string().optional().catch(undefined);

export const appealFormSectionSchema = z.object({
  id: z.string(),
  title: z.string().catch(''),
  description: optionalText,
  order: z.number().catch(0),
  hideByDefault: z.boolean().optional().catch(undefined),
});

export function appealFormFieldSchema<const Types extends readonly string[]>(types: Types) {
  return z.object({
    id: z.string(),
    type: z.enum(types),
    label: z.string().catch(''),
    description: optionalText,
    required: z.boolean().catch(false),
    options: z.array(z.string()).optional().catch(undefined),
    order: z.number().catch(0),
    sectionId: optionalText,
    optionSectionMapping: z.record(z.string(), z.string()).optional().catch(undefined),
  });
}

export function validEntries<T>(schema: z.ZodType<T>, value: unknown): T[] {
  return (Array.isArray(value) ? value : []).flatMap((entry: unknown) => {
    const parsed = schema.safeParse(entry);
    return parsed.success ? [parsed.data] : [];
  });
}

export function requestedFields<T extends { type: string; required: boolean }>(fields: readonly T[], visitorStorageFull: boolean): T[] {
  return fields.map((field) => visitorStorageFull && field.type === 'file_upload' ? { ...field, required: false } : field);
}

export function byOrder<T extends { order: number }>(items: readonly T[]): T[] {
  return [...items].sort((a, b) => a.order - b.order);
}
