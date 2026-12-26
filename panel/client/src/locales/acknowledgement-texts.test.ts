import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readLines, readLocale, REFERENCE_LOCALE, translatedLocales, type LocaleStrings } from '../../../test-support/locale-files.ts';
import { repositoryFile } from '../../../test-support/repository-files.ts';

interface AcknowledgementText {
  readonly kind: string;
  readonly revision: string;
  readonly key: string;
  readonly digest: string;
}

const published = readLines(repositoryFile('backend/src/test/resources/golden/acknowledgement-texts.txt'))
  .map((line): AcknowledgementText => {
    const [kind = '', revision = '', key = '', digest = ''] = line.split(' ');
    return { kind, revision, key, digest };
  })
  .filter(({ key }) => key !== '' && key !== '-');

function digestOf(strings: LocaleStrings, key: string): string {
  return createHash('sha256').update(strings.get(key) ?? '').digest('hex');
}

await test('every acknowledged warning matches the text its revision was published with', () => {
  const english = readLocale(REFERENCE_LOCALE);
  assert.ok(published.length > 0);
  for (const { kind, revision, key, digest } of published) {
    assert.equal(digestOf(english, key), digest,
      `${key} changed: bump the ${kind} revision past ${revision} and replace its line (revision and digest) in acknowledgement-texts.txt`);
  }
});

await test('every translated warning was confirmed for the revision the owner acknowledges', () => {
  const confirmed = readLines(new URL('./acknowledgement-translations.txt', import.meta.url));
  const locales = translatedLocales().map((code) => ({ code, strings: readLocale(code) }));
  const expected = published.flatMap(({ kind, revision, key }) => locales.map(({ code, strings }) => ({
    code,
    key,
    subject: `${kind} ${revision} ${code} `,
    line: `${kind} ${revision} ${code} ${digestOf(strings, key)}`,
  })));

  for (const { code, key, line, subject } of expected) {
    const revisionConfirmed = confirmed.some((entry) => entry.startsWith(subject));
    assert.ok(confirmed.includes(line), revisionConfirmed
      ? `the ${code} text of ${key} changed: compare it with the English text, then change only its digest in acknowledgement-translations.txt: ${line}`
      : `the ${code} text of ${key} is not confirmed for this revision: compare it with the English text, then put this line into acknowledgement-translations.txt: ${line}`);
  }
  assert.deepEqual(confirmed, expected.map(({ line }) => line));
});
