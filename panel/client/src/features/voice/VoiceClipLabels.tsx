import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { SegmentedControl } from '@/components/ui/SegmentedControl';
import { toast } from '@/components/ui/use-toast';
import {
  VOICE_VERDICTS,
  useLabelVoiceClip,
  type VoiceClip,
  type VoiceVerdictId,
} from '@/features/voice/voice-clips';
import { describeError } from '@/api/http-error';
import { maxLengthOf } from '@/api/proto-bounds';
import { VoiceClipLabelSchema } from '@proto/modl/v1/voice_panel_pb.ts';
import { NO_LABEL_EDITS, changedLabels, shownLabel, withLabelEdit, withoutSubmitted, type LabelDraft } from './voice-label-edits';

const NOTES_MAX_LENGTH = maxLengthOf(VoiceClipLabelSchema.field.notes);

const VERDICT_KEYS: Readonly<Record<VoiceVerdictId, string>> = {
  abusive: 'voiceClip.labels.verdicts.abusive',
  clean: 'voiceClip.labels.verdicts.clean',
  unsure: 'voiceClip.labels.verdicts.unsure',
};

export function VoiceClipLabels({ clip }: { readonly clip: VoiceClip }) {
  const { t } = useTranslation();
  const submit = useLabelVoiceClip(clip.id);
  const [edits, setEdits] = useState(NO_LABEL_EDITS);
  const changes = changedLabels(clip, edits);
  const options = VOICE_VERDICTS.map((verdict) => ({ value: verdict, label: t(VERDICT_KEYS[verdict]) }));

  const edit = (trackIndex: number, change: Partial<LabelDraft>) => {
    setEdits((current) => withLabelEdit(clip, current, trackIndex, change));
  };

  const save = () => {
    submit.mutate({ revision: clip.revision, labels: changes }, {
      onSuccess: () => {
        setEdits((current) => withoutSubmitted(current, edits));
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
          const { verdict, notes } = shownLabel(clip, edits, track.index);
          return (
            <li key={track.index} className="space-y-1.5" data-voice-label-track={track.index}>
              <p className="text-sm">{track.speakerName}</p>
              <SegmentedControl
                label={t('voiceClip.labels.verdict', { name: track.speakerName })}
                value={verdict}
                options={options}
                onValueChange={(chosen) => { edit(track.index, { verdict: chosen }); }}
              />
              <Input
                value={notes}
                maxLength={NOTES_MAX_LENGTH}
                disabled={verdict === undefined}
                placeholder={t('voiceClip.labels.notes')}
                aria-label={t('voiceClip.labels.notesFor', { name: track.speakerName })}
                onChange={(event) => { edit(track.index, { notes: event.target.value }); }}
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
