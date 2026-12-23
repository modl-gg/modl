import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { SegmentedControl } from '@/components/ui/segmented-control';
import { useToast } from '@/hooks/use-toast';
import {
  VOICE_VERDICTS,
  useLabelVoiceClip,
  type VoiceClip,
  type VoiceTrackLabel,
  type VoiceVerdictId,
} from '@/hooks/data/voice-clips';
import { describeError } from '@/lib/http-error';

const NOTES_MAX_LENGTH = 2000;

const VERDICT_KEYS: Readonly<Record<VoiceVerdictId, string>> = {
  abusive: 'voiceClip.labels.verdicts.abusive',
  clean: 'voiceClip.labels.verdicts.clean',
  unsure: 'voiceClip.labels.verdicts.unsure',
};

interface LabelDraft {
  readonly verdict: VoiceVerdictId | undefined;
  readonly notes: string;
}

function draftsOf(clip: VoiceClip): ReadonlyMap<number, LabelDraft> {
  const saved = new Map(clip.labels.map((label) => [label.trackIndex, label]));
  return new Map(clip.tracks.map((track) => {
    const label = saved.get(track.index);
    return [track.index, { verdict: label?.verdict, notes: label?.notes ?? '' }];
  }));
}

function changedLabels(clip: VoiceClip, drafts: ReadonlyMap<number, LabelDraft>): VoiceTrackLabel[] {
  const saved = new Map(clip.labels.map((label) => [label.trackIndex, label]));
  return [...drafts].flatMap(([trackIndex, draft]) => {
    if (draft.verdict === undefined) return [];
    const notes = draft.notes.trim();
    const before = saved.get(trackIndex);
    if (before?.verdict === draft.verdict && before.notes === notes) return [];
    return [{ trackIndex, verdict: draft.verdict, notes }];
  });
}

export function VoiceClipLabels({ clip }: { readonly clip: VoiceClip }) {
  const { t } = useTranslation();
  const { toast } = useToast();
  const submit = useLabelVoiceClip(clip.id);
  const [drafts, setDrafts] = useState(() => draftsOf(clip));
  const changes = changedLabels(clip, drafts);
  const options = VOICE_VERDICTS.map((verdict) => ({ value: verdict, label: t(VERDICT_KEYS[verdict]) }));

  const edit = (trackIndex: number, change: (draft: LabelDraft) => LabelDraft) => {
    setDrafts((current) => {
      const next = new Map(current);
      next.set(trackIndex, change(current.get(trackIndex) ?? { verdict: undefined, notes: '' }));
      return next;
    });
  };

  const save = () => {
    submit.mutate(changes, {
      onSuccess: () => {
        toast({ title: t('toast.success'), description: t('voiceClip.labels.saved') });
      },
      onError: (error) => {
        toast({ title: t('toast.error'), description: describeError(error, t('voiceClip.labels.saveFailed')), variant: 'destructive' });
      },
    });
  };

  return (
    <section className="space-y-2" data-voice-labels>
      <h3 className="text-sm font-medium">{t('voiceClip.labels.title')}</h3>
      <ul className="space-y-3">
        {clip.tracks.map((track) => {
          const draft = drafts.get(track.index);
          return (
            <li key={track.index} className="space-y-1.5" data-voice-label-track={track.index}>
              <p className="text-sm">{track.speakerName}</p>
              <SegmentedControl
                label={t('voiceClip.labels.verdict', { name: track.speakerName })}
                value={draft?.verdict}
                options={options}
                onValueChange={(verdict) => { edit(track.index, (current) => ({ ...current, verdict })); }}
              />
              <Input
                value={draft?.notes ?? ''}
                maxLength={NOTES_MAX_LENGTH}
                placeholder={t('voiceClip.labels.notes')}
                aria-label={t('voiceClip.labels.notesFor', { name: track.speakerName })}
                onChange={(event) => {
                  const notes = event.target.value;
                  edit(track.index, (current) => ({ ...current, notes }));
                }}
              />
            </li>
          );
        })}
      </ul>
      <div className="flex justify-end">
        <Button type="button" size="sm" disabled={changes.length === 0 || submit.isPending} onClick={save}>
          {t('voiceClip.labels.save')}
        </Button>
      </div>
    </section>
  );
}
