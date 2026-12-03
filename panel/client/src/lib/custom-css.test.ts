import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { PUBLIC_CUSTOM_CSS_MAX_BYTES, customCssFits } from './custom-css.ts';

const SETTINGS_PROTO = new URL('../../../../proto/proto/modl/v1/settings.proto', import.meta.url);
const CUSTOM_CSS_RULE = /message UpdatePublicCustomCssRequest \{[^}]*string css = \d+ \[\(buf\.validate\.field\)\.string\.max_bytes = (\d+)\]/;

await test('the custom CSS limit is 1 MiB, the limit of the save request', () => {
  const rule = CUSTOM_CSS_RULE.exec(readFileSync(SETTINGS_PROTO, 'utf8'));
  assert.equal(PUBLIC_CUSTOM_CSS_MAX_BYTES, 1024 * 1024);
  assert.equal(Number(rule?.[1]), PUBLIC_CUSTOM_CSS_MAX_BYTES);
});

await test('a stylesheet fits up to the last byte of the limit, counted in UTF-8', () => {
  assert.equal(customCssFits('a'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES)), true);
  assert.equal(customCssFits('a'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES + 1)), false);
  assert.equal(customCssFits('é'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES / 2)), true);
  assert.equal(customCssFits(`${'é'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES / 2)}a`), false);
});
