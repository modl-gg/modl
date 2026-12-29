import test from 'node:test';
import assert from 'node:assert/strict';
import { FRAGMENT_LINK, INVITATION_LINK } from './token-link.ts';

const PATH = { pathname: '/accept-invitation', search: '', hash: '' };

await test('the token is read from the fragment of a link', () => {
  for (const link of [FRAGMENT_LINK, INVITATION_LINK]) {
    assert.equal(link.tokenIn({ ...PATH, hash: '#token=a.B_c-9~' }), 'a.B_c-9~');
    assert.equal(link.tokenIn({ ...PATH, hash: '#next=1&token=abc' }), 'abc');
  }
});

await test('a fragment without a token gives an empty token', () => {
  for (const hash of ['', '#', '#section', '#token=']) {
    assert.equal(FRAGMENT_LINK.tokenIn({ ...PATH, hash }), '');
    assert.equal(INVITATION_LINK.tokenIn({ ...PATH, hash }), '');
  }
});

await test('only an invitation link may carry its token in the query, and its fragment wins', () => {
  assert.equal(INVITATION_LINK.tokenIn({ ...PATH, search: '?token=a.B_c-9~' }), 'a.B_c-9~');
  assert.equal(INVITATION_LINK.tokenIn({ ...PATH, search: '?token=query', hash: '#token=fragment' }), 'fragment');
  assert.equal(INVITATION_LINK.tokenIn({ ...PATH, search: '?token=query', hash: '#section' }), 'query');
  assert.equal(INVITATION_LINK.tokenIn({ ...PATH, search: '?other=query' }), '');
  assert.equal(FRAGMENT_LINK.tokenIn({ ...PATH, search: '?token=query' }), '');
});

await test('the address keeps everything but the token', () => {
  assert.equal(FRAGMENT_LINK.withoutToken({ ...PATH, search: '?next=1', hash: '#token=abc' }), '/accept-invitation?next=1');
  assert.equal(INVITATION_LINK.withoutToken({ ...PATH, search: '?token=abc' }), '/accept-invitation');
  assert.equal(INVITATION_LINK.withoutToken({ ...PATH, search: '?token=abc&next=1', hash: '#token=def' }), '/accept-invitation?next=1');
});
