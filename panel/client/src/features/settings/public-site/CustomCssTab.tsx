import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { Textarea } from '@/components/ui/Textarea';
import { DEFAULT_PUBLIC_CUSTOM_CSS, usePublicCustomCss, useSavePublicCustomCss } from '@/features/public-theme/use-public-theme-settings';
import { customCssFits } from '@/features/settings/public-site/custom-css';
import { CssPresetPicker } from './CssPresetPicker';
import { FoldedSection } from '@/components/ui/FoldedSection';
import { SwitchRow } from '../layout/SettingFields';
import { SettingsLoadPlaceholder } from '../layout/SettingsSections';
import { rejectionTextOf } from '../save/rejection-text';
import { useVersionedSettingsDraft } from '../save/use-settings-draft';

const REJECTION_KEYS: Readonly<Record<string, string>> = {
  CUSTOM_CSS_TOO_LARGE: 'settings.customCss.tooLarge',
  CUSTOM_CSS_INVALID_CHARACTER: 'settings.customCss.invalidCharacter',
  CUSTOM_CSS_IMPORT: 'settings.customCss.import',
  CUSTOM_CSS_MARKUP: 'settings.customCss.markup',
  CUSTOM_CSS_SCRIPT: 'settings.customCss.script',
};

export function CustomCssTab() {
  const { t } = useTranslation();
  const id = useId();
  const stylesheet = usePublicCustomCss();
  const saveStylesheet = useSavePublicCustomCss();
  const draft = useVersionedSettingsDraft({
    persisted: stylesheet.data,
    fallback: DEFAULT_PUBLIC_CUSTOM_CSS,
    save: async (write) => ({ saved: await saveStylesheet.mutateAsync(write) }),
    isValid: ({ css }) => customCssFits(css),
    describeRejection: rejectionTextOf(REJECTION_KEYS, t),
  });

  if (stylesheet.data === undefined) return <SettingsLoadPlaceholder loads={[stylesheet]} />;

  const { css, enabled } = draft.value;
  const changeCss = (next: string) => { draft.update((current) => ({ ...current, css: next })); };
  const tooLarge = !customCssFits(css);

  return (
    <div className="space-y-6">
      <SwitchRow
        id={`${id}-enabled`}
        label={t('settings.customCss.enabled')}
        checked={enabled}
        onChange={(turnedOn) => { draft.update((current) => ({ ...current, enabled: turnedOn })); }}
      />
      <FoldedSection label={t('settings.customCss.examples')}>
        <CssPresetPicker css={css} onPick={changeCss} />
      </FoldedSection>
      <Textarea
        value={css}
        onChange={(event) => { changeCss(event.target.value); }}
        aria-label={t('settings.pages.customCss')}
        aria-invalid={tooLarge}
        spellCheck={false}
        autoCapitalize="off"
        autoComplete="off"
        autoCorrect="off"
        rows={24}
        className="min-h-[24rem] font-mono text-xs md:text-xs"
      />
      {tooLarge && <p className="text-sm text-destructive-text">{t('settings.customCss.tooLarge')}</p>}
    </div>
  );
}
