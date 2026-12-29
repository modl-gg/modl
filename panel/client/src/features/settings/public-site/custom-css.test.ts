import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { repositoryFile } from '../../../../../test-support/repository-files.ts';
import { PUBLIC_CUSTOM_CSS_MAX_BYTES, customCssFits } from './custom-css.ts';

const CUSTOM_CSS_POLICY = repositoryFile('backend/src/main/java/gg/modl/backend/theme/service/CustomCssPolicy.java');
const POLICY_LIMIT = /public static final int MAX_BYTES = ([\d\s*]+);/;

function bytesOf(expression: string | undefined): number {
  return (expression ?? '').split('*').map(Number).reduce((product, factor) => product * factor, 1);
}

await test('the custom CSS limit is 1 MiB, the limit the server enforces', () => {
  const limit = POLICY_LIMIT.exec(readFileSync(CUSTOM_CSS_POLICY, 'utf8'));
  assert.equal(PUBLIC_CUSTOM_CSS_MAX_BYTES, 1024 * 1024);
  assert.equal(bytesOf(limit?.[1]), PUBLIC_CUSTOM_CSS_MAX_BYTES);
});

await test('a stylesheet fits up to the last byte of the limit, counted in UTF-8', () => {
  assert.equal(customCssFits('a'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES)), true);
  assert.equal(customCssFits('a'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES + 1)), false);
  assert.equal(customCssFits('é'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES / 2)), true);
  assert.equal(customCssFits(`${'é'.repeat(PUBLIC_CUSTOM_CSS_MAX_BYTES / 2)}a`), false);
});
