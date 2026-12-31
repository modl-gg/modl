import test from 'node:test';
import assert from 'node:assert/strict';
import i18next from 'i18next';
import { violationText } from './violation-text.ts';

const i18n = i18next.createInstance();
await i18n.init({
  lng: 'en',
  resources: {
    en: {
      translation: {
        submitTicket: { invalidEmailDesc: 'invalid email', requiredFieldMissingDesc: 'complete {{label}}' },
        refusals: { formChanged: 'changed {{label}}' },
      },
    },
  },
});

function textFor(code: string | undefined): string {
  return violationText({ field: 'why', message: 'server text', code }, 'Why', i18n.t);
}

await test('a refused field is explained by its code, and an unknown code means the form changed', () => {
  assert.equal(textFor('INVALID_EMAIL'), 'invalid email');
  assert.equal(textFor('REQUIRED'), 'complete Why');
  assert.equal(textFor('NOT_AN_OPTION'), 'changed Why');
  assert.equal(textFor(undefined), 'changed Why');
});
