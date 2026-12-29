import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

import { repositoryFile } from '../../../../test-support/repository-files.ts';
import { HOMEPAGE_TEXT_LIMITS } from './limits.ts';
import { PASSWORD_MAX_CODE_POINTS, PASSWORD_MIN_CODE_POINTS } from '@/features/auth/password/password-policy.ts';
import { PUNISHMENT_POINTS_RANGE } from './moderation/punishment-types/punishment-type-limits.ts';
import { MAX_OLD_COPIES } from './system/storage/storage-move.ts';

const BACKEND = 'backend/src/main/java/gg/modl/backend';

function javaConstants(path: string): (name: string) => number {
  const source = readFileSync(repositoryFile(`${BACKEND}/${path}`), 'utf8');
  return (name) => {
    const value = new RegExp(`static final int ${name} = ([\\d_]+);`).exec(source)?.[1];
    assert.ok(value !== undefined, `${path} has no ${name}`);
    return Number(value.replaceAll('_', ''));
  };
}

await test('the homepage text limits are the ones the server enforces', () => {
  const homepage = javaConstants('homepage/service/HomepageSettingsValues.java');
  assert.deepEqual(HOMEPAGE_TEXT_LIMITS, {
    taglineLength: homepage('MAX_TAGLINE_LENGTH'),
    serverAddressLength: homepage('MAX_SERVER_ADDRESS_LENGTH'),
    footerLinks: homepage('MAX_FOOTER_LINKS'),
    footerLinkLabelLength: homepage('MAX_LINK_LABEL_LENGTH'),
    footerLinkUrlLength: homepage('MAX_LINK_URL_LENGTH'),
  });
});

await test('the number of old storage copies is the one the server enforces', () => {
  assert.equal(MAX_OLD_COPIES, javaConstants('storage/backend/StorageBackendSettings.java')('MAX_OLD_COPIES'));
});

await test('the password length is the one the server enforces', () => {
  const password = javaConstants('auth/password/PasswordPolicy.java');
  assert.equal(PASSWORD_MIN_CODE_POINTS, password('MIN_CODE_POINTS'));
  assert.equal(PASSWORD_MAX_CODE_POINTS, password('MAX_CODE_POINTS'));
});

await test('the punishment points are the ones the server enforces', () => {
  const requests = javaConstants('infrastructure/validation/RequestValidationLimits.java');
  assert.deepEqual(PUNISHMENT_POINTS_RANGE, {
    min: requests('PUNISHMENT_POINTS_MIN'),
    max: requests('PUNISHMENT_POINTS_MAX'),
  });
});
