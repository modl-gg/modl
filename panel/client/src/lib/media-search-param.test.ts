import test from 'node:test';
import assert from 'node:assert/strict';

import { mediaPositionOf, withMediaParam, withoutMediaParam } from './media-search-param.ts';

void test('the position is set and cleared with the media id', () => {
  const opened = withMediaParam('tab=voice', 'voice', 'clip-1', 12_345.6);
  assert.equal(new URLSearchParams(opened).get('voice'), 'clip-1');
  assert.equal(mediaPositionOf(opened, 'voice'), 12_346);
  assert.equal(mediaPositionOf(withMediaParam(opened, 'voice', 'clip-2'), 'voice'), null);
  assert.equal(withoutMediaParam(opened, 'voice'), 'tab=voice');
});

void test('positions that are not whole milliseconds are ignored', () => {
  assert.equal(mediaPositionOf('voice=a&voiceAt=-5', 'voice'), null);
  assert.equal(mediaPositionOf('voice=a&voiceAt=1e9', 'voice'), null);
  assert.equal(mediaPositionOf('voice=a', 'voice'), null);
});
