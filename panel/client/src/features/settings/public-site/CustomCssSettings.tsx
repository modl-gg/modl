import { useTranslation } from 'react-i18next';
import { Textarea } from '@/components/ui/Textarea';
import { usePublicCustomCss, useSavePublicCustomCss } from '@/features/public-theme/use-public-theme-settings';
import { customCssFits } from '@/features/settings/public-site/custom-css';
import { OpenPublicSiteButton } from './OpenPublicPageButton';
import { SettingsPageAction, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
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

const CustomCssSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const stylesheet = usePublicCustomCss();
  const saveStylesheet = useSavePublicCustomCss();
  const draft = useVersionedSettingsDraft({
    persisted: stylesheet.data,
    fallback: '',
    save: async (write) => ({ saved: await saveStylesheet.mutateAsync(write) }),
    isValid: customCssFits,
    describeRejection: rejectionTextOf(REJECTION_KEYS, t),
  });

  if (stylesheet.data === undefined) return <SettingsLoadPlaceholder loads={[stylesheet]} />;

  const tooLarge = !customCssFits(draft.value);

  return (
    <div className="space-y-2">
      <SettingsPageAction>
        <OpenPublicSiteButton />
      </SettingsPageAction>
      <Textarea
        value={draft.value}
        onChange={(event) => { draft.update(event.target.value); }}
        aria-label={t('settings.pages.customCss')}
        aria-invalid={tooLarge}
        disabled={!canModify}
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
};

export default CustomCssSettings;
