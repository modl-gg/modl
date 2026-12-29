import test from 'node:test';
import assert from 'node:assert/strict';

import { mayReuseStoredPassword, needsPasswordEntry } from './mail-password-reuse.ts';

const STORED = { host: 'smtp.example.com', port: 587, username: 'mailer', starttls: true };
const WITH_PASSWORD = { settings: STORED, passwordSet: true };

await test('the stored password is reused on the same server and account whatever the host case', () => {
  assert.equal(mayReuseStoredPassword({ ...STORED, host: ' SMTP.Example.com ' }, STORED), true);
  assert.equal(needsPasswordEntry({ ...STORED, host: 'SMTP.example.com' }, WITH_PASSWORD), false);
});

await test('another host, port, or account needs the password again', () => {
  assert.equal(needsPasswordEntry({ ...STORED, host: 'smtp.example.net' }, WITH_PASSWORD), true);
  assert.equal(needsPasswordEntry({ ...STORED, port: 2525 }, WITH_PASSWORD), true);
  assert.equal(needsPasswordEntry({ ...STORED, username: 'other' }, WITH_PASSWORD), true);
});

await test('turning encryption off needs the password again', () => {
  assert.equal(mayReuseStoredPassword({ ...STORED, starttls: false }, STORED), false);
  assert.equal(needsPasswordEntry({ ...STORED, starttls: false }, WITH_PASSWORD), true);
  const implicitTls = { ...STORED, port: 465, starttls: false };
  assert.equal(needsPasswordEntry(implicitTls, { settings: implicitTls, passwordSet: true }), false);
  const plain = { ...STORED, starttls: false };
  assert.equal(needsPasswordEntry({ ...plain, starttls: true }, { settings: plain, passwordSet: true }), false);
});

await test('a blank username never needs a password', () => {
  assert.equal(needsPasswordEntry({ host: 'relay.example.net', port: 25, username: '  ', starttls: false }, WITH_PASSWORD), false);
});

await test('without a stored password nothing needs entering', () => {
  assert.equal(needsPasswordEntry({ ...STORED, host: 'smtp.example.net' }, { settings: STORED, passwordSet: false }), false);
});
