import test from 'node:test';
import assert from 'node:assert/strict';

import { punishmentOptionsLayout } from '../manual-punishments.ts';
import { allPunishmentTypes, categorizePunishmentTypes } from './punishment-categories.ts';
import {
  buildPunishmentRequest,
  durationInputValue,
  evidenceInit,
  isWebUrl,
  parseDurationInput,
  punishmentFormIssue,
  silentToggleState,
  voiceToggleState,
  type PunishmentRequestContext,
  type PunishmentRequestForm,
  type PunishmentRequestType,
  type UploadedEvidenceFile,
} from './punishment-request.ts';

const HOUR = 60 * 60 * 1000;

const context: PunishmentRequestContext = {
  punishmentTypes: [
    { name: 'Kick', ordinal: 0 },
    { name: 'Manual Mute', ordinal: 1 },
    { name: 'Linked Ban', ordinal: 4 },
    { name: 'Chat Abuse', ordinal: 6, silentToggleDefault: false },
    { name: 'Bad Skin', ordinal: 7, singleSeverityPunishment: true },
    { name: 'Bad Name', ordinal: 8, permanentUntilUsernameChange: true },
  ],
  ticketIds: ['abc123'],
};

await test('a form without a type is rejected first', () => {
  assert.deepEqual(buildPunishmentRequest({}, context), { ok: false, issue: 'missingCategory' });
});

await test('an ordinal that is not a configured type is unknown before anything else is checked', () => {
  assert.deepEqual(buildPunishmentRequest({ selectedTypeOrdinal: 99 }, context), { ok: false, issue: 'unknownType' });
});

await test('manual punishments that are shown to the player may go without a reason', () => {
  const result = buildPunishmentRequest({ selectedTypeOrdinal: 0, reason: '  ' }, context);
  assert.ok(result.ok);
  assert.equal(result.request.reason, undefined);
});

await test('multi severity punishments need a severity', () => {
  assert.deepEqual(buildPunishmentRequest({ selectedTypeOrdinal: 6 }, context), { ok: false, issue: 'missingSeverity' });
});

await test('a single severity punishment without a level leaves the decision to the history on the server', () => {
  const result = buildPunishmentRequest({ selectedTypeOrdinal: 7 }, context);
  assert.ok(result.ok);
  assert.equal(result.request.severity, 'single');
  assert.equal(result.request.status, undefined);
});

await test('punishments that last until the player changes their name or skin need no severity and send none', () => {
  const result = buildPunishmentRequest({ selectedTypeOrdinal: 8, selectedSeverity: 'Regular' }, context);
  assert.equal(result.ok, true);
  assert.ok(result.ok);
  assert.equal(result.request.typeOrdinal, 8);
  assert.equal(result.request.severity, undefined);
  assert.equal(result.request.status, undefined);
});

await test('the form issue the apply button checks is the one the request is rejected with', () => {
  const mute = { name: 'Manual Mute', ordinal: 1 };
  const form = { selectedTypeOrdinal: 1, reason: 'spam' };
  assert.equal(punishmentFormIssue(form, mute), 'invalidDuration');
  assert.deepEqual(buildPunishmentRequest(form, context), { ok: false, issue: 'invalidDuration' });
  assert.equal(punishmentFormIssue({ ...form, isPermanent: true }, mute), null);
});

await test('a manual mute sends its duration in the request and needs a known unit unless it is permanent', () => {
  const mute = { selectedTypeOrdinal: 1, reason: 'spam' };
  assert.deepEqual(buildPunishmentRequest({ ...mute, duration: { value: 0, unit: 'hours' } }, context), { ok: false, issue: 'invalidDuration' });
  assert.deepEqual(buildPunishmentRequest({ ...mute, duration: { value: 2, unit: 'fortnights' } }, context), { ok: false, issue: 'invalidDuration' });
  const permanent = buildPunishmentRequest({ ...mute, isPermanent: true, duration: { value: 2, unit: 'hours' } }, context);
  assert.ok(permanent.ok);
  assert.equal(permanent.request.duration, undefined);
  const timed = buildPunishmentRequest({ ...mute, duration: { value: 2, unit: 'hours' } }, context);
  assert.ok(timed.ok);
  assert.equal(timed.request.duration, 2 * HOUR);
  assert.equal(timed.request.reason, 'spam');
});

await test('a multi severity request maps the severity and leaves duration and offense status to the server', () => {
  const result = buildPunishmentRequest({ selectedTypeOrdinal: 6, selectedSeverity: 'Aggravated', silentPunishment: true }, context);
  assert.ok(result.ok);
  assert.equal(result.request.typeOrdinal, 6);
  assert.equal(result.request.severity, 'severe');
  assert.equal(result.request.status, undefined);
  assert.equal(result.request.duration, undefined);
  assert.equal(result.request.reason, undefined);
  assert.deepEqual(result.request.data, {
    silent: true,
    altBlocking: undefined,
    wipeAfterExpiry: undefined,
    voiceMute: undefined,
    linkedBanId: undefined,
  });
});

await test('a single severity request records the chosen offense level', () => {
  const result = buildPunishmentRequest({ selectedTypeOrdinal: 7, selectedOffenseLevel: 'medium' }, context);
  assert.ok(result.ok);
  assert.equal(result.request.severity, 'single');
  assert.equal(result.request.status, 'medium');
  assert.equal(result.request.duration, undefined);
});

await test('manual punishments ignore a leftover severity', () => {
  const result = buildPunishmentRequest({ selectedTypeOrdinal: 4, selectedSeverity: 'Regular', banToLink: 'KQZPTRMA' }, context);
  assert.ok(result.ok);
  assert.equal(result.request.severity, undefined);
});

await test('a linked ban cannot be applied until the ban it links to is chosen', () => {
  const linkedBan = { name: 'Linked Ban', ordinal: 4 };
  const form = { selectedTypeOrdinal: 4 };
  assert.equal(punishmentFormIssue(form, linkedBan), 'missingLinkedBan');
  assert.equal(punishmentFormIssue({ ...form, banToLink: '   ' }, linkedBan), 'missingLinkedBan');
  assert.deepEqual(buildPunishmentRequest(form, context), { ok: false, issue: 'missingLinkedBan' });
  assert.equal(punishmentFormIssue({ ...form, banToLink: 'KQZPTRMA' }, linkedBan), null);
});

await test('options, notes, the linked ban id and tickets are carried over', () => {
  const result = buildPunishmentRequest({
    selectedTypeOrdinal: 4,
    altBlocking: true,
    statWiping: true,
    banToLink: ' KQZPTRMA ',
    staffNotes: '  repeat offender ',
    attachReports: [' abc123 ', 'def456', 'ticket-def456', ''],
  }, context);
  assert.ok(result.ok);
  assert.deepEqual(result.request.notes, [{ text: 'repeat offender' }]);
  assert.deepEqual(result.request.attachedTicketIds, ['abc123', 'def456', 'ticket-def456']);
  assert.equal(result.request.data.linkedBanId, 'KQZPTRMA');
  assert.equal(result.request.data.altBlocking, true);
  assert.equal(result.request.data.wipeAfterExpiry, true);
});

await test('a manual ban sends the alt-blocking and stat wipe options its type is configured with', () => {
  const result = buildPunishmentRequest({
    selectedTypeOrdinal: 2,
    isPermanent: true,
    altBlocking: true,
    statWiping: true,
  }, { punishmentTypes: [{ name: 'Manual Ban', ordinal: 2 }] });
  assert.ok(result.ok);
  assert.equal(result.request.typeOrdinal, 2);
  assert.deepEqual(result.request.data, {
    silent: undefined,
    altBlocking: true,
    wipeAfterExpiry: true,
    voiceMute: undefined,
    linkedBanId: undefined,
  });
});

await test('a renamed type is still found by its ordinal', () => {
  const result = buildPunishmentRequest(
    { selectedTypeOrdinal: 6, selectedSeverity: 'Regular' },
    { punishmentTypes: [{ name: 'Chat Offense', ordinal: 6 }] },
  );
  assert.ok(result.ok);
  assert.equal(result.request.typeOrdinal, 6);
  assert.equal(result.request.severity, 'regular');
});

await test('a blacklist offers and sends alt blocking, stat wipe, and silent', () => {
  assert.deepEqual(punishmentOptionsLayout('Blacklist'), { kind: 'configured' });
  const result = buildPunishmentRequest(
    { selectedTypeOrdinal: 5, altBlocking: true, statWiping: true, silentPunishment: true },
    { punishmentTypes: [{ name: 'Blacklist', ordinal: 5, silentToggleDefault: false }] },
  );
  assert.ok(result.ok);
  assert.deepEqual(result.request.data, {
    silent: true,
    altBlocking: true,
    wipeAfterExpiry: true,
    voiceMute: undefined,
    linkedBanId: undefined,
  });
});

await test('the manual kick and ban forms offer only the options their type is configured with', () => {
  assert.deepEqual(punishmentOptionsLayout('Kick'), { kind: 'configured' });
  assert.deepEqual(punishmentOptionsLayout('Manual Ban'), { kind: 'configured' });
});

const screenshot: UploadedEvidenceFile = { url: '/v1/storage/a.png', fileName: 'a.png', fileType: 'image/png', fileSize: 42 };

await test('evidence entries become uploaded files, links, or text', () => {
  const result = buildPunishmentRequest({
    selectedTypeOrdinal: 6,
    selectedSeverity: 'Lenient',
    evidence: [
      { text: '', file: screenshot },
      { text: 'https://cdn.example.com/clip.mp4', file: null },
      { text: 'httpd crashed', file: null },
      { text: ' said a bad word ', file: null },
      { text: '', file: null },
      { text: '{"url":"/v1/storage/b.png","fileName":"b.png"}', file: null },
    ],
  }, context);
  assert.ok(result.ok);
  assert.deepEqual(result.request.evidence, [
    { text: 'a.png', type: 'file', fileUrl: '/v1/storage/a.png', fileName: 'a.png', fileType: 'image/png', fileSize: 42 },
    { text: 'https://cdn.example.com/clip.mp4', type: 'url' },
    { text: 'httpd crashed', type: 'text' },
    { text: 'said a bad word', type: 'text' },
    { text: '{"url":"/v1/storage/b.png","fileName":"b.png"}', type: 'text' },
  ]);
});

await test('a text typed beside an uploaded file is sent with it', () => {
  const sent = { type: 'file', fileUrl: '/v1/storage/a.png', fileName: 'a.png', fileType: 'image/png', fileSize: 42 };
  assert.deepEqual(evidenceInit({ text: ' fly hack at spawn ', file: screenshot }), { text: 'fly hack at spawn', ...sent });
  assert.deepEqual(evidenceInit({ text: 'https://example.com', file: screenshot }), { text: 'https://example.com', ...sent });
  assert.deepEqual(evidenceInit({ text: '  ', file: screenshot }), { text: 'a.png', ...sent });
});

await test('an entry without a file is a link, a text, or nothing', () => {
  assert.deepEqual(evidenceInit({ text: ' https://example.com/a ', file: null }), { text: 'https://example.com/a', type: 'url' });
  assert.deepEqual(evidenceInit({ text: 'note', file: null }), { text: 'note', type: 'text' });
  assert.equal(evidenceInit({ text: '   ', file: null }), null);
});

await test('only http and https links count as web urls', () => {
  assert.equal(isWebUrl('https://example.com/a'), true);
  assert.equal(isWebUrl('http://example.com'), true);
  assert.equal(isWebUrl('javascript:alert(1)'), false);
  assert.equal(isWebUrl('http://exa mple'), false);
  assert.equal(isWebUrl('not a link'), false);
});

await test('a cleared or non-positive duration input is zero, so the form reports it instead of inventing a value', () => {
  assert.equal(parseDurationInput(''), 0);
  assert.equal(parseDurationInput('7'), 7);
  assert.equal(parseDurationInput('-3'), 0);
  assert.equal(parseDurationInput('0'), 0);
  assert.equal(parseDurationInput('abc'), 0);
});

await test('the duration input shows only positive values', () => {
  assert.equal(durationInputValue(undefined), '');
  assert.equal(durationInputValue(0), '');
  assert.equal(durationInputValue(5), 5);
});

await test('a mute sends the voice choice only when staff changed it and shows the default of its type until then', () => {
  const types: PunishmentRequestContext = {
    punishmentTypes: [
      { name: 'Manual Mute', ordinal: 1, voiceToggleDefault: true },
      { name: 'Spam', ordinal: 9, singleSeverityPunishment: true, voiceToggleDefault: false },
      { name: 'Voice Abuse', ordinal: 10, singleSeverityPunishment: true },
    ],
  };
  const voiceOf = (form: Parameters<typeof buildPunishmentRequest>[0]) => {
    const result = buildPunishmentRequest(form, types);
    assert.ok(result.ok);
    return result.request.data.voiceMute;
  };
  const manualMute = { selectedTypeOrdinal: 1, isPermanent: true };
  assert.equal(voiceOf(manualMute), undefined);
  assert.equal(voiceOf({ ...manualMute, voiceMute: false }), false);
  assert.equal(voiceOf({ selectedTypeOrdinal: 9 }), undefined);
  assert.equal(voiceOf({ selectedTypeOrdinal: 9, voiceMute: true }), true);
  assert.equal(voiceOf({ selectedTypeOrdinal: 10, voiceMute: false }), undefined);

  const [manualMuteType, spamType, voiceAbuseType] = types.punishmentTypes;
  assert.ok(manualMuteType !== undefined && spamType !== undefined && voiceAbuseType !== undefined);
  assert.equal(voiceToggleState({}, manualMuteType), true);
  assert.equal(voiceToggleState({ voiceMute: false }, manualMuteType), false);
  assert.equal(voiceToggleState({}, spamType), false);
  assert.equal(voiceToggleState({ voiceMute: true }, voiceAbuseType), undefined);
});

function silentOf(form: PunishmentRequestForm, punishmentTypes: readonly PunishmentRequestType[]): boolean | undefined {
  const result = buildPunishmentRequest(form, { punishmentTypes });
  assert.ok(result.ok);
  return result.request.data.silent;
}

await test('every form shows the silent default of its type, and what it shows is sent', () => {
  const forms: readonly PunishmentRequestForm[] = [
    { selectedTypeOrdinal: 0 },
    { selectedTypeOrdinal: 3 },
    { selectedTypeOrdinal: 4, banToLink: 'KQZPTRMA' },
  ];
  for (const form of forms) {
    for (const silentToggleDefault of [true, false]) {
      const punishmentTypes = [
        { name: 'Kick', ordinal: 0, silentToggleDefault },
        { name: 'Security Ban', ordinal: 3, silentToggleDefault },
        { name: 'Linked Ban', ordinal: 4, silentToggleDefault },
      ];
      assert.equal(silentToggleState(form, { name: 'Any', silentToggleDefault }), silentToggleDefault);
      assert.equal(silentOf(form, punishmentTypes), silentToggleDefault);
      for (const silentPunishment of [true, false]) {
        const chosen = { ...form, silentPunishment };
        assert.equal(silentToggleState(chosen, { name: 'Any', silentToggleDefault }), silentPunishment);
        assert.equal(silentOf(chosen, punishmentTypes), silentPunishment);
      }
    }
  }
});

await test('while the punishment types are loading or failed to load, silence is left to the server', () => {
  const standIns = allPunishmentTypes(categorizePunishmentTypes([]));
  const securityBan = standIns.find((type) => type.ordinal === 3);
  assert.ok(securityBan !== undefined);
  for (const silentPunishment of [undefined, true, false]) {
    const form = { selectedTypeOrdinal: 3, silentPunishment };
    assert.equal(silentToggleState(form, securityBan), undefined);
    assert.equal(silentOf(form, standIns), undefined);
  }
});

await test('an open form follows a changed silent default until staff choose', () => {
  const untouched = { selectedTypeOrdinal: 3 };
  const chosen = { selectedTypeOrdinal: 3, silentPunishment: true };
  const before = { name: 'Security Ban', ordinal: 3, silentToggleDefault: true };
  const after = { ...before, silentToggleDefault: false };
  assert.equal(silentOf(untouched, [before]), true);
  assert.equal(silentToggleState(untouched, after), false);
  assert.equal(silentOf(untouched, [after]), false);
  assert.equal(silentToggleState(chosen, after), true);
  assert.equal(silentOf(chosen, [after]), true);
});
