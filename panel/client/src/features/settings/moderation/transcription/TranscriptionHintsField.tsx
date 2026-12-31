import { useTranslation } from 'react-i18next';
import { Field } from '@/components/ui/Field';
import { Textarea } from '@/components/ui/Textarea';
import { useUpdateTranscriptionSettings, type TranscriptionSettingsState } from '@/features/settings/moderation/transcription/use-transcription-settings';
import { MAX_HINT_TERM_LENGTH, MAX_HINT_TERMS, hintTermsText, parsedHintTerms } from '@/features/settings/moderation/transcription/transcription-settings';
import { FIELD_WIDTH } from '../../layout/SettingsSections';
import { useSettingsDraft } from '../../save/use-settings-draft';
import { transcriptionErrorMessageKey } from './transcription-messages';

const HINTS_MAX_LENGTH = MAX_HINT_TERMS * (MAX_HINT_TERM_LENGTH + 1);

type HintSettings = Pick<TranscriptionSettingsState, 'hintTerms'>;

function textOf(settings: HintSettings): string {
  return hintTermsText(settings.hintTerms);
}

export function TranscriptionHintsField({ settings }: { settings: HintSettings }) {
  const { t } = useTranslation();
  const update = useUpdateTranscriptionSettings();
  const draft = useSettingsDraft({
    snapshot: settings,
    fallback: textOf(settings),
    valueOf: textOf,
    isValid: (value) => parsedHintTerms(value) !== null,
    save: async (value): Promise<HintSettings | null> => {
      const hintTerms = parsedHintTerms(value);
      if (hintTerms === null) return null;
      return update.mutateAsync({ hintTerms });
    },
    describeRejection: (error) => t(transcriptionErrorMessageKey(error, 'settings.transcription.hints.saveFailed')),
  });
  const valid = parsedHintTerms(draft.value) !== null;

  return (
    <Field
      label={t('settings.transcription.hints.title')}
      hint={t('settings.transcription.hints.label')}
      error={valid ? null : t('settings.transcription.error.hintsInvalid')}
      className={FIELD_WIDTH.text}
    >
      {(control) => (
        <Textarea
          {...control}
          rows={5}
          spellCheck={false}
          maxLength={HINTS_MAX_LENGTH}
          value={draft.value}
          onChange={(event) => { draft.update(event.target.value); }}
        />
      )}
    </Field>
  );
}
