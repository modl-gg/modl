import test from 'node:test';
import assert from 'node:assert/strict';
import type { VoiceClip, VoiceTrackInfo, VoiceTrackLabel } from '../../hooks/data/voice-clips.ts';
import { NO_LABEL_EDITS, changedLabels, shownLabel, withLabelEdit, withoutSubmitted } from './voice-label-edits.ts';

const TARGET: VoiceTrackInfo = { index: 0, speakerUuid: 'target', speakerName: 'Target', role: 'target', speechMs: 800 };
const CONTEXT: VoiceTrackInfo = { index: 1, speakerUuid: 'other', speakerName: 'Other', role: 'context', speechMs: 600 };

function clipWith(...labels: VoiceTrackLabel[]): Pick<VoiceClip, 'labels' | 'tracks'> {
  return { labels, tracks: [TARGET, CONTEXT] };
}

await test('a label that arrives later shows on an untouched track and is not sent again', () => {
  const edits = withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { verdict: 'abusive' });
  const later = clipWith({ trackIndex: 1, verdict: 'clean', notes: 'just music' });

  assert.deepEqual(shownLabel(later, edits, 1), { verdict: 'clean', notes: 'just music' });
  assert.deepEqual(changedLabels(later, edits), [{ trackIndex: 0, verdict: 'abusive', notes: '' }]);
});

await test('an edit wins over a label that arrives later', () => {
  const edits = withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { verdict: 'abusive' });
  const later = clipWith({ trackIndex: 0, verdict: 'clean', notes: '' });

  assert.deepEqual(changedLabels(later, edits), [{ trackIndex: 0, verdict: 'abusive', notes: '' }]);
});

await test('a changed verdict keeps notes that arrived later', () => {
  const edits = withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { verdict: 'abusive' });
  const later = clipWith({ trackIndex: 0, verdict: 'unsure', notes: 'listen at 0:12' });

  assert.deepEqual(changedLabels(later, edits), [{ trackIndex: 0, verdict: 'abusive', notes: 'listen at 0:12' }]);
});

await test('an edit back to the saved label is no change', () => {
  const clip = clipWith({ trackIndex: 0, verdict: 'clean', notes: 'fine' });
  const changed = withLabelEdit(clipWith(), withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { verdict: 'abusive' }), 0, { notes: 'rude' });
  assert.deepEqual(changedLabels(clip, changed), [{ trackIndex: 0, verdict: 'abusive', notes: 'rude' }]);

  const back = withLabelEdit(clipWith(), changed, 0, { verdict: 'clean', notes: ' fine ' });
  assert.deepEqual(changedLabels(clip, back), []);
});

await test('cleared notes are a change', () => {
  const clip = clipWith({ trackIndex: 0, verdict: 'clean', notes: 'fine' });
  assert.deepEqual(changedLabels(clip, withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { notes: '' })), [{ trackIndex: 0, verdict: 'clean', notes: '' }]);
});

await test('notes without a verdict are not sent', () => {
  assert.deepEqual(changedLabels(clipWith(), withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { notes: 'rude' })), []);
});

await test('an edit made during the save stays', () => {
  const submitted = withLabelEdit(clipWith(), withLabelEdit(clipWith(), NO_LABEL_EDITS, 0, { verdict: 'abusive' }), 1, { verdict: 'clean' });
  const edited = withLabelEdit(clipWith(), submitted, 1, { notes: 'only singing' });

  const left = withoutSubmitted(edited, submitted);
  assert.deepEqual([...left], [['other/0', { verdict: 'clean', notes: 'only singing' }]]);
  assert.equal(withoutSubmitted(submitted, submitted).size, 0);
});

await test('an edit follows its speaker when a rewrite moves the tracks and never lands on another one', () => {
  const reporter: VoiceTrackInfo = { index: 1, speakerUuid: 'reporter', speakerName: 'Reporter', role: 'reporter', speechMs: 400 };
  const mono: VoiceTrackInfo = { ...CONTEXT, index: 2 };
  const stereo: VoiceTrackInfo = { ...CONTEXT, index: 3 };
  const before = { labels: [], tracks: [TARGET, reporter, mono, stereo] };
  const after = { labels: [], tracks: [TARGET, { ...mono, index: 1 }, { ...stereo, index: 2 }] };
  const onReporter = withLabelEdit(before, NO_LABEL_EDITS, 1, { verdict: 'unsure' });
  const edits = withLabelEdit(before, onReporter, 3, { verdict: 'abusive', notes: 'threats' });

  assert.deepEqual(shownLabel(after, edits, 1), { verdict: undefined, notes: '' });
  assert.deepEqual(changedLabels(after, edits), [{ trackIndex: 2, verdict: 'abusive', notes: 'threats' }]);
});
