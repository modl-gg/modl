import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

import { repositoryFile } from '../../../../../../test-support/repository-files.ts';
import { WEBHOOK_DELIVERY_EVENTS, WEBHOOK_FAILURE_REASONS, webhookDeliveryFailureOf } from './webhook-delivery.ts';
import { z } from '@/lib/zod.ts';

const WEBHOOK_PACKAGE = 'backend/src/main/java/gg/modl/backend/webhook';
const texts = z.object({
  settings: z.object({ webhook: z.object({ failureEvents: z.record(z.string(), z.string()), failureReasons: z.record(z.string(), z.string()) }) }),
}).parse(JSON.parse(readFileSync(new URL('../../../../locales/en.json', import.meta.url), 'utf8'))).settings.webhook;

function namesIn(file: string, pattern: RegExp): string[] {
  const source = readFileSync(repositoryFile(`${WEBHOOK_PACKAGE}/${file}`), 'utf8');
  return Array.from(source.matchAll(pattern), (match) => match[1] ?? '').sort();
}

await test('the panel knows every webhook event the server reports, with a text', () => {
  const events = namesIn('WebhookEvent.java', /^ {4}[A-Z_]+\("([A-Za-z]+)"/gm);
  assert.deepEqual([...WEBHOOK_DELIVERY_EVENTS].sort(), events);
  assert.deepEqual(Object.keys(texts.failureEvents).sort(), events);
});

await test('the panel knows every failure reason the server reports, with a text', () => {
  const reasons = namesIn('WebhookFailureReason.java', /^ {4}([A-Z_]+)(?:\([a-z]+\))?[,;]$/gm);
  assert.deepEqual([...WEBHOOK_FAILURE_REASONS].sort(), reasons);
  assert.deepEqual(Object.keys(texts.failureReasons).sort(), reasons);
});

await test('a failed Automod alert is shown', () => {
  assert.deepEqual(webhookDeliveryFailureOf({ failedAt: 5n, event: 'automod', reason: 'REJECTED', httpStatus: 404 }),
    { failedAt: 5, event: 'automod', reason: 'REJECTED', httpStatus: 404 });
});

await test('a failure this panel cannot name is left out', () => {
  assert.equal(webhookDeliveryFailureOf(undefined), undefined);
  assert.equal(webhookDeliveryFailureOf({ failedAt: 5n, event: 'later', reason: 'REJECTED', httpStatus: 404 }), undefined);
});
