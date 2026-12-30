import test from 'node:test';
import assert from 'node:assert/strict';

import { PROFILE_TABS, profileTabOf, visibleProfileTabs } from './profile-tabs.ts';

function valuesOf(tabs: readonly { readonly value: string }[]): string[] {
  return tabs.map((tab) => tab.value);
}

const FULL_ACCESS = { tickets: true, punish: true, voiceData: true, voiceLogs: true, voiceWatch: true };
const NO_ACCESS = { tickets: false, punish: false, voiceData: false, voiceLogs: false, voiceWatch: false };

await test('the tickets tab is shown only with access to the player tickets feed', () => {
  assert.deepEqual(valuesOf(visibleProfileTabs(FULL_ACCESS)), valuesOf(PROFILE_TABS));
  assert.deepEqual(
    valuesOf(visibleProfileTabs({ ...FULL_ACCESS, tickets: false })),
    ['punishment', 'history', 'notes', 'replays', 'voice', 'accounts'],
  );
});

await test('the punish tab is shown only when a punishment type can be applied', () => {
  assert.deepEqual(valuesOf(visibleProfileTabs(NO_ACCESS)), ['history', 'notes', 'replays', 'accounts']);
});

await test('the voice tab is shown with access to any part of it', () => {
  for (const part of ['voiceData', 'voiceLogs', 'voiceWatch'] as const) {
    assert.ok(valuesOf(visibleProfileTabs({ ...NO_ACCESS, [part]: true })).includes('voice'));
  }
});

await test('the profile opens on the punish tab, or on the history without it', () => {
  assert.equal(profileTabOf(null, visibleProfileTabs(FULL_ACCESS)), 'punishment');
  assert.equal(profileTabOf(null, visibleProfileTabs({ ...FULL_ACCESS, punish: false })), 'history');
});

await test('a tab that is not shown falls back to the first tab', () => {
  const withoutTickets = visibleProfileTabs({ ...FULL_ACCESS, tickets: false });
  assert.equal(profileTabOf('tickets', withoutTickets), 'punishment');
  assert.equal(profileTabOf('notes', withoutTickets), 'notes');
  assert.equal(profileTabOf('tickets', visibleProfileTabs(FULL_ACCESS)), 'tickets');
  assert.equal(profileTabOf('unknown', visibleProfileTabs(NO_ACCESS)), 'history');
});
