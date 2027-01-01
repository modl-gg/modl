import test from 'node:test';
import assert from 'node:assert/strict';
import type { AppealFormField, AppealFormSettings } from '@/features/form/forms.ts';
import {
  FALLBACK_REASON_FIELD_ID,
  MAX_FILES_PER_APPEAL,
  MAX_FILES_PER_FIELD,
  appealFieldSchemas,
  parseAppealFormSettings,
  appealFieldText,
  appealSubmission,
  carriedAppealAnswers,
  fileSlotsOfField,
  visibleAppealFields,
  visibleAppealSections,
  type AppealFieldSchema,
  type AppealFormValues,
  type AppealValidationMessages,
} from './appeal-form.ts';

const messages: AppealValidationMessages = {
  required: (label) => `required:${label}`,
  tooShort: (label, count) => `tooShort:${label}:${String(count)}`,
  mustBeChecked: (label) => `mustBeChecked:${label}`,
  selectAtLeastOne: (label) => `selectAtLeastOne:${label}`,
  explanationTooShort: (count) => `explanationTooShort:${String(count)}`,
};

function errorOf(schema: AppealFieldSchema | undefined, value: unknown): string | undefined {
  return schema?.safeParse(value).error?.issues[0]?.message;
}

function field(id: string, type: AppealFormField['type'], overrides: Partial<AppealFormField> = {}): AppealFormField {
  return { id, type, label: id, required: false, order: 0, ...overrides };
}

const upload = { id: 'k1', url: 'https://cdn.example/a.png', key: 'k1', fileName: 'a.png', fileType: 'image/png', fileSize: 12 };

const branchingForm: AppealFormSettings = {
  fields: [
    field('kind', 'dropdown', { options: ['Ban', 'Mute'], sectionId: 'main', optionSectionMapping: { Ban: 'ban', Mute: 'mute' } }),
    field('banStory', 'textarea', { label: 'What happened', required: true, sectionId: 'ban' }),
    field('muteStory', 'textarea', { label: 'Which message', required: true, sectionId: 'mute' }),
  ],
  sections: [
    { id: 'main', title: 'Main', order: 0 },
    { id: 'ban', title: 'Ban', order: 1, hideByDefault: true },
    { id: 'mute', title: 'Mute', order: 2, hideByDefault: true },
  ],
};

function values(answers: Record<string, AppealFormValues[string]>): AppealFormValues {
  return { banId: 'ABC123', email: 'player@example.com', ...answers };
}

function isJsonValue(value: unknown): boolean {
  if (value === null || ['string', 'number', 'boolean'].includes(typeof value)) return true;
  if (Array.isArray(value)) return value.every(isJsonValue);
  return typeof value === 'object' && Object.values(value).every(isJsonValue);
}

await test('a checkbox about why and an evidence upload are submitted as labelled answers and attachments', () => {
  const form: AppealFormSettings = {
    fields: [
      field('understood', 'checkbox', { label: 'I understand why I was banned' }),
      field('screenshots', 'file_upload', { label: 'Evidence' }),
      field('story', 'textarea', { label: 'Your reason' }),
    ],
    sections: [],
  };

  const submission = appealSubmission(form, values({ understood: true, screenshots: [upload], story: 'I was not cheating at all.' }));

  assert.equal('reason' in submission, false);
  assert.equal('evidence' in submission, false);
  assert.deepEqual(submission.additionalData, { understood: true, story: 'I was not cheating at all.' });
  assert.deepEqual(submission.attachments, [{ url: upload.url, fileName: 'a.png', fileType: 'image/png', fileSize: 12, fieldId: 'screenshots', fieldLabel: 'Evidence' }]);
  assert.equal(isJsonValue(submission), true);
});

await test('system values never become answers', () => {
  const form: AppealFormSettings = { fields: [field('email', 'text'), field('story', 'text')], sections: [] };

  const submission = appealSubmission(form, values({ story: 'Hello' }));

  assert.deepEqual(submission.additionalData, { story: 'Hello' });
});

await test('the fallback reason is submitted', () => {
  const submission = appealSubmission({ fields: [], sections: [] }, values({ [FALLBACK_REASON_FIELD_ID]: 'Please lift my ban, it was a mistake.' }));

  assert.deepEqual(submission.additionalData, { [FALLBACK_REASON_FIELD_ID]: 'Please lift my ban, it was a mistake.' });
});

await test('a required field in a section the chosen option hides is neither required nor submitted', () => {
  const answers = values({ kind: 'Ban', banStory: 'I was falsely accused of flying.', muteStory: 'stale text' });

  assert.deepEqual(visibleAppealFields(branchingForm, answers).map((visible) => visible.id), ['kind', 'banStory']);
  const schemas = appealFieldSchemas(branchingForm, answers, messages);
  const muteStory = schemas['muteStory'];
  assert.ok(muteStory);
  assert.equal(muteStory.safeParse('').success, true);
  assert.equal(muteStory.safeParse(undefined).success, true);
  assert.equal(schemas['banStory']?.safeParse('').success, false);
  const submission = appealSubmission(branchingForm, answers);
  assert.deepEqual(submission.additionalData, { kind: 'Ban', banStory: 'I was falsely accused of flying.' });
});

await test('a section hidden by default becomes required once an option shows it', () => {
  assert.deepEqual([...visibleAppealSections(branchingForm, values({ kind: '' }))], ['main']);

  const schemas = appealFieldSchemas(branchingForm, values({ kind: 'Ban' }), messages);
  const banStory = schemas['banStory'];
  assert.notEqual(banStory, undefined);
  assert.equal(banStory?.safeParse('').success, false);
});

await test('a conditional section follows its trigger field', () => {
  assert.equal(visibleAppealSections(branchingForm, values({ kind: 'Mute' })).has('mute'), true);
  assert.equal(visibleAppealSections(branchingForm, values({ kind: 'Ban' })).has('mute'), false);
});

await test('checked boxes and selected options show their mapped sections', () => {
  const form: AppealFormSettings = {
    fields: [
      field('agree', 'checkbox', { optionSectionMapping: { true: 'agreed' } }),
      field('topics', 'checkboxes', { options: ['Chat', 'Combat'], optionSectionMapping: { Combat: 'combat' } }),
    ],
    sections: [
      { id: 'agreed', title: 'Agreed', order: 0, hideByDefault: true },
      { id: 'combat', title: 'Combat', order: 1, hideByDefault: true },
    ],
  };

  assert.deepEqual([...visibleAppealSections(form, values({ agree: false, topics: ['Chat'] }))], []);
  assert.deepEqual([...visibleAppealSections(form, values({ agree: true, topics: ['Chat', 'Combat'] }))], ['agreed', 'combat']);
});

await test('validation errors come from the supplied messages', () => {
  const form: AppealFormSettings = {
    fields: [
      field('name', 'text', { label: 'Name', required: true }),
      field('story', 'textarea', { label: 'Story', required: true }),
      field('rules', 'checkbox', { label: 'Rules', required: true }),
      field('topics', 'checkboxes', { label: 'Topics', options: ['Chat'], required: true }),
      field('proof', 'file_upload', { label: 'Proof', required: true }),
    ],
    sections: [],
  };

  const schemas = appealFieldSchemas(form, values({}), messages);

  assert.equal(errorOf(schemas['name'], ''), 'required:Name');
  assert.equal(errorOf(schemas['story'], 'short'), 'tooShort:Story:10');
  assert.equal(errorOf(schemas['rules'], false), 'mustBeChecked:Rules');
  assert.equal(errorOf(schemas['topics'], []), 'selectAtLeastOne:Topics');
  assert.equal(schemas['proof']?.safeParse([]).success, false);
  assert.equal(errorOf(schemas['story'], 'long enough story'), undefined);
});

await test('spaces do not answer a required text and an answer keeps its own spaces', () => {
  const form: AppealFormSettings = {
    fields: [field('name', 'text', { label: 'Name', required: true }), field('story', 'textarea', { label: 'Story', required: true })],
    sections: [],
  };

  const schemas = appealFieldSchemas(form, values({}), messages);

  assert.equal(errorOf(schemas['name'], '   '), 'required:Name');
  assert.equal(errorOf(schemas['name'], '\u200b\u2800'), 'required:Name');
  assert.equal(schemas['name']?.safeParse(' a ').data, ' a ');
  assert.equal(errorOf(schemas['story'], `short${' '.repeat(20)}`), 'tooShort:Story:10');

  const fallback = appealFieldSchemas({ fields: [], sections: [] }, values({}), messages);
  assert.equal(errorOf(fallback[FALLBACK_REASON_FIELD_ID], ' '.repeat(40)), 'explanationTooShort:20');
  assert.equal(errorOf(fallback[FALLBACK_REASON_FIELD_ID], '\u200b'.repeat(40)), 'explanationTooShort:20');
});

await test('the fallback reason asks for a detailed explanation through the supplied message', () => {
  const schemas = appealFieldSchemas({ fields: [], sections: [] }, values({}), messages);

  assert.equal(errorOf(schemas[FALLBACK_REASON_FIELD_ID], 'too short'), 'explanationTooShort:20');
  assert.equal(schemas[FALLBACK_REASON_FIELD_ID]?.safeParse('This explanation is long enough.').success, true);
});

await test('answers read as text the way ticket forms store them', () => {
  assert.equal(appealFieldText(undefined), undefined);
  assert.equal(appealFieldText('Ban'), 'Ban');
  assert.equal(appealFieldText(true), 'true');
  assert.equal(appealFieldText(false), 'false');
  assert.equal(appealFieldText(['Chat', 'Combat']), 'Chat,Combat');
  assert.equal(appealFieldText([upload]), '');
});

await test('an appeal form keeps every appeal field type and drops ticket-only and unknown ones', () => {
  const received = {
    fields: ['text', 'textarea', 'dropdown', 'multiple_choice', 'checkbox', 'checkboxes', 'file_upload', 'description', 'unknown']
      .map((type, order) => ({ id: type, type, label: type, required: false, order })),
    sections: [],
  };

  assert.deepEqual(
    parseAppealFormSettings(received).fields.map((parsed) => parsed.type),
    ['text', 'textarea', 'dropdown', 'multiple_choice', 'checkbox', 'checkboxes', 'file_upload'],
  );
});

await test('answers move to an edited form as far as it still takes them', () => {
  const edited = [
    field('kind', 'dropdown', { options: ['Ban'] }),
    field('causes', 'checkboxes', { options: ['Lag', 'Ping'] }),
    field('agree', 'checkbox'),
    field('story', 'textarea'),
    field('proof', 'file_upload'),
  ];

  const carried = carriedAppealAnswers(edited, values({
    kind: 'Mute', causes: ['Lag', 'Skill'], agree: 'yes', story: 'It was not me', proof: [upload], removed: 'old answer',
  }));

  assert.deepEqual(carried, values({ kind: '', causes: ['Lag'], agree: false, story: 'It was not me', proof: [upload] }));
});

await test('the files of all fields together stay within what the server takes', () => {
  const ids = ['a', 'b', 'c', 'd', 'e'];
  const form: AppealFormSettings = { fields: ids.map((id) => field(id, 'file_upload')), sections: [] };
  const files = (count: number) => Array.from({ length: count }, (_, index) => ({
    id: String(index), url: `/media/${String(index)}.png`, key: String(index), fileName: 'a.png', fileType: 'image/png', fileSize: 1,
  }));
  const idle = new Set<string>();
  const full = values(Object.fromEntries(ids.slice(0, 4).map((id) => [id, files(MAX_FILES_PER_FIELD)])));

  assert.equal(MAX_FILES_PER_APPEAL, 20);
  assert.equal(fileSlotsOfField(form, values({}), idle, 'e'), MAX_FILES_PER_FIELD);
  assert.equal(fileSlotsOfField(form, full, idle, 'e'), 0);
  assert.equal(fileSlotsOfField(form, full, idle, 'a'), MAX_FILES_PER_FIELD);
  assert.equal(fileSlotsOfField(form, { ...full, d: files(2) }, idle, 'e'), 3);
  assert.equal(fileSlotsOfField(form, { ...full, d: files(2) }, new Set(['d']), 'e'), 0);
});
