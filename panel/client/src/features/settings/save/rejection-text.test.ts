import test from 'node:test';
import assert from 'node:assert/strict';
import i18next from 'i18next';
import { ApiHttpError } from '@/api/http-error';
import { rejectionTextOf } from './rejection-text.ts';

const i18n = i18next.createInstance();
await i18n.init({ lng: 'en', resources: { en: { translation: { css: { tooLarge: 'Too large.' } } } } });

const rejectionText = rejectionTextOf({ CUSTOM_CSS_TOO_LARGE: 'css.tooLarge' }, i18n.t);

function refusal(body: object): ApiHttpError {
  return new ApiHttpError(400, 'Bad Request', JSON.stringify(body));
}

await test('a refusal with a known code gets the text of its key', () => {
  assert.equal(rejectionText(refusal({ code: 'CUSTOM_CSS_TOO_LARGE', message: 'too large' })), 'Too large.');
});

await test('an unknown code, a code that is also an object member, and an error without a code have no text of their own', () => {
  assert.equal(rejectionText(refusal({ code: 'CUSTOM_CSS_IMPORT' })), null);
  assert.equal(rejectionText(refusal({ code: 'toString' })), null);
  assert.equal(rejectionText(refusal({ message: 'too large' })), null);
  assert.equal(rejectionText(new Error('network')), null);
});
