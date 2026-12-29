import test from 'node:test';
import assert from 'node:assert/strict';
import type { AiConnectionInfo } from '@/features/settings/moderation/ai-connection/ai';
import { liveModelDraft, liveModelSave, parsedTokenPrice } from './live-model.ts';

const CONNECTION: AiConnectionInfo = {
  provider: 'openai',
  baseUrl: 'https://api.openai.com/v1',
  hasApiKey: true,
  model: 'report-model',
  outputMode: null,
  verifiedAt: null,
  liveModel: 'live-model',
  livePrices: { inputPerMillionTokens: 0.15, outputPerMillionTokens: null },
  resolvedScope: 'public',
};

await test('the saved live model and prices become the draft', () => {
  assert.deepEqual(liveModelDraft(CONNECTION), { model: 'live-model', inputPrice: '0.15', outputPrice: '' });
  assert.deepEqual(liveModelDraft({ ...CONNECTION, liveModel: null, livePrices: null }), { model: '', inputPrice: '', outputPrice: '' });
});

await test('a save names only the live model and its prices', () => {
  assert.deepEqual(liveModelSave('openai', { model: ' live-model ', inputPrice: '0.15', outputPrice: '0' }), {
    provider: 'openai',
    activate: false,
    liveModel: 'live-model',
    livePrices: { inputPerMillionTokens: 0.15, outputPerMillionTokens: 0 },
  });
});

await test('an empty model is sent so the server clears it', () => {
  assert.equal(liveModelSave('openai', { model: '', inputPrice: '', outputPrice: '' })?.liveModel, '');
});

await test('empty prices are cleared', () => {
  assert.deepEqual(
    liveModelSave('openai', { model: 'live-model', inputPrice: '', outputPrice: ' ' })?.livePrices,
    { inputPerMillionTokens: null, outputPerMillionTokens: null },
  );
});

await test('a price the server refuses is not sent', () => {
  assert.equal(parsedTokenPrice('1000000'), 1_000_000);
  assert.equal(parsedTokenPrice('0.000001'), 0.000001);
  for (const raw of ['1000001', '-1', '1e3', '0,15', 'free']) {
    assert.equal(parsedTokenPrice(raw), undefined, raw);
    assert.equal(liveModelSave('openai', { model: 'live-model', inputPrice: raw, outputPrice: '' }), null, raw);
  }
});
