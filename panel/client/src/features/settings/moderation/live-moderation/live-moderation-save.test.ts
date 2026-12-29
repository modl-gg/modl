import test from 'node:test';
import assert from 'node:assert/strict';

import { LiveChatMode } from '@proto/modl/v1/live_moderation_pb.ts';
import { ProcessingAcknowledgementKind } from '@proto/modl/v1/settings_pb.ts';
import {
  EMPTY_LIVE_MODERATION,
  NO_HEURISTIC_LIMITS,
  type LiveModerationValue,
  type VersionedLiveModeration,
} from '@/features/settings/moderation/live-moderation/live-moderation';
import { liveSaveChangesDataFlow, liveSaveRequest } from './live-moderation-save.ts';

const WATCHING: LiveModerationValue = {
  ...EMPTY_LIVE_MODERATION,
  dataFlow: { ...EMPTY_LIVE_MODERATION.dataFlow, voiceMode: 'observe' },
};

function stored(acknowledged: boolean, value: LiveModerationValue = WATCHING): VersionedLiveModeration {
  return {
    value,
    version: 7,
    choiceMade: true,
    rulesRevision: '',
    screeningKind: 'none',
    screeningAcknowledgementMissing: false,
    escalationReady: false,
    outcomeDefaults: { muteMinutes: 0, ticketWithoutEscalation: 0 },
    voice: { transcriptionReady: true, everyoneAllowed: false, acknowledged, requirements: { liveTranscription: 3 } },
    heuristicLimits: NO_HEURISTIC_LIMITS,
  };
}

await test('a policy change is sent without the fields only the owner may change', () => {
  const value: LiveModerationValue = {
    ...WATCHING,
    policy: { ...WATCHING.policy, raid: { ...WATCHING.policy.raid, repeatPlayers: 9 } },
  };

  const request = liveSaveRequest(stored(true), value);

  assert.equal(liveSaveChangesDataFlow(stored(true), value), false);
  assert.equal(request.expectedVersion, 7n);
  assert.equal(request.raid?.repeatPlayers, 9);
  assert.equal(request.chatMode, undefined);
  assert.equal(request.voiceMode, undefined);
  assert.equal(request.voice, undefined);
  assert.deepEqual(request.acknowledgements, []);
});

await test('a changed mode is sent as a data flow change', () => {
  const value: LiveModerationValue = { ...WATCHING, dataFlow: { ...WATCHING.dataFlow, chatMode: 'act' } };

  assert.equal(liveSaveChangesDataFlow(stored(true), value), true);
  assert.equal(liveSaveRequest(stored(true), value).chatMode, LiveChatMode.ACT);
});

await test('a new acknowledgement alone is sent as a data flow change with the revision that was shown', () => {
  const value: LiveModerationValue = { ...WATCHING, acknowledgeLiveTranscription: true };

  const { acknowledgements } = liveSaveRequest(stored(false), value);

  assert.equal(liveSaveChangesDataFlow(stored(false), value), true);
  assert.deepEqual(acknowledgements.map(({ kind, textRevision }) => ({ kind, textRevision })), [
    { kind: ProcessingAcknowledgementKind.LIVE_TRANSCRIPTION, textRevision: 3 },
  ]);
});

await test('an acknowledgement that is already held changes nothing', () => {
  assert.equal(liveSaveChangesDataFlow(stored(true), { ...WATCHING, acknowledgeLiveTranscription: true }), false);
});

await test('a switched off outcome and a missing threshold are left out of the request', () => {
  const value: LiveModerationValue = {
    ...WATCHING,
    policy: {
      ...WATCHING.policy,
      outcomes: {
        ...WATCHING.policy.outcomes,
        ticketWithoutEscalation: null,
        rules: [{ outcomeTarget: '8', mode: 'flag', maxMinutes: 30 }],
      },
    },
  };

  const outcomes = liveSaveRequest(stored(true), value).outcomes;

  assert.equal(outcomes?.ticketWithoutEscalation, undefined);
  assert.equal(outcomes?.rules[0]?.maxMinutes, undefined);
});
