import assert from 'node:assert/strict';
import test from 'node:test';
import { isCompleteVerificationCode, verificationCodeInput } from './verification-code';

await test('a verification code keeps only digits up to the length the server sent', () => {
  assert.equal(verificationCodeInput('12a3-4567', 6), '123456');
  assert.equal(verificationCodeInput('12a3-4567', null), '1234567');
  assert.equal(verificationCodeInput(' 123456', 6), '123456');
  assert.equal(verificationCodeInput('123 456', 6), '123456');
});

await test('a verification code is complete only at the length the server sent', () => {
  assert.equal(isCompleteVerificationCode('12345', 6), false);
  assert.equal(isCompleteVerificationCode('123456', 6), true);
  assert.equal(isCompleteVerificationCode('', null), false);
  assert.equal(isCompleteVerificationCode('1', null), true);
});
