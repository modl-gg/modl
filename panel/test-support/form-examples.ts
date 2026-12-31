import { readFileSync } from 'node:fs';
import { z } from '../client/src/lib/zod.ts';
import { appealFormSectionSchema } from '../client/src/features/form/form-definition.ts';
import { repositoryFile } from './repository-files.ts';

const outcome = {
  name: z.string(),
  files: z.array(z.string()).default([]),
  accepted: z.record(z.string(), z.unknown()).optional(),
  refused: z.array(z.string()).optional(),
  visitorStorageFull: z.boolean().default(false),
};

const ticketSection = appealFormSectionSchema.extend({
  showIfFieldId: z.string().optional(),
  showIfValue: z.string().optional(),
  showIfValues: z.array(z.string()).optional(),
});

const examplesSchema = z.object({
  tickets: z.array(z.object({
    ...outcome,
    form: z.object({
      fields: z.array(z.unknown()).default([]),
      sections: z.array(ticketSection).default([]),
      requireEmail: z.boolean().default(false),
      requireEmailAuth: z.boolean().default(false),
      allowEmailNotifications: z.boolean().default(true),
    }),
    answers: z.record(z.string(), z.string()).default({}),
    email: z.string().default(''),
    emailAuth: z.boolean().default(false),
    emailDelivery: z.boolean().default(false),
    keptEmail: z.string().optional(),
    emailCodes: z.boolean().default(false),
  })),
  emails: z.object({ accepted: z.array(z.string()), refused: z.array(z.string()) }),
  appeals: z.array(z.object({
    ...outcome,
    form: z.object({ fields: z.array(z.unknown()).default([]), sections: z.array(z.unknown()).default([]) }),
    answers: z.record(z.string(), z.union([z.string(), z.boolean(), z.array(z.string())])).default({}),
  })),
});

export function formExamples(): z.infer<typeof examplesSchema> {
  const text = readFileSync(repositoryFile('backend/src/test/resources/golden/form-answers.json'), 'utf8');
  return examplesSchema.parse(JSON.parse(text));
}
