import test from 'node:test';
import assert from 'node:assert/strict';

import { PROFILE_TABS, profileTabOf, visibleProfileTabs } from './profile-tabs.ts';

function valuesOf(tabs: readonly { readonly value: string }[]): string[] {
  return tabs.map((tab) => tab.value);
}

const FULL_ACCESS = { tickets: true, punish: true, voiceData: true, voiceLogs: true };

await test('the tickets tab is shown only with access to the player tickets feed', () => {
  assert.deepEqual(valuesOf(visibleProfileTabs(FULL_ACCESS)), valuesOf(PROFILE_TABS));
  assert.deepEqual(
    valuesOf(visibleProfileTabs({ ...FULL_ACCESS, tickets: false })),
    ['history', 'linked', 'notes', 'replays', 'names', 'addresses', 'voicelogs', 'voice', 'punishment'],
  );
});

await test('the punish tab is shown only when a punishment type can be applied', () => {
  assert.deepEqual(
    valuesOf(visibleProfileTabs({ tickets: false, punish: false, voiceData: false, voiceLogs: false })),
    ['history', 'linked', 'notes', 'replays', 'names', 'addresses'],
  );
});

await test('the voice log and the voice data tabs are granted apart', () => {
  assert.ok(!valuesOf(visibleProfileTabs({ ...FULL_ACCESS, voiceLogs: false })).includes('voicelogs'));
  assert.ok(valuesOf(visibleProfileTabs({ ...FULL_ACCESS, voiceData: false })).includes('voicelogs'));
});

await test('a tab that is not shown falls back to the history tab', () => {
  const withoutTickets = visibleProfileTabs({ ...FULL_ACCESS, tickets: false });
  assert.equal(profileTabOf('tickets', withoutTickets), 'history');
  assert.equal(profileTabOf('notes', withoutTickets), 'notes');
  assert.equal(profileTabOf('tickets', visibleProfileTabs(FULL_ACCESS)), 'tickets');
  assert.equal(profileTabOf('punishment', visibleProfileTabs({ ...FULL_ACCESS, punish: false })), 'history');
  assert.equal(profileTabOf('unknown', PROFILE_TABS), 'history');
});
