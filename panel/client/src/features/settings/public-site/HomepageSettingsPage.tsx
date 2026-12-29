import { useId, useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Switch } from '@/components/ui/Switch';
import {
  DEFAULT_HOMEPAGE_SETTINGS,
  useHomepageSettings,
  useSaveHomepageSettings,
} from '@/features/homepage/homepage-settings';
import { HOMEPAGE_TEXT_LIMITS } from '@/features/settings/limits';
import { FooterLinkSettings } from './FooterLinkSettings';
import { homepageDraftOf, homepageSettingsOf, isHomepageDraftValid, type HomepageDraft } from './homepage-draft';
import { HomepageCardList } from './HomepageCardSettings';
import { OpenHomepageButton } from './OpenPublicPageButton';
import { SettingsPageAction, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { SettingsDndProvider } from '../save/SettingsDndProvider';
import { rejectionTextOf } from '../save/rejection-text';
import { useVersionedSettingsDraft } from '../save/use-settings-draft';

const WHITESPACE = /\s/g;

const REJECTION_KEYS: Readonly<Record<string, string>> = {
  HOMEPAGE_TEXT_INVALID: 'settings.homepage.textInvalid',
  HOMEPAGE_CARD_INVALID: 'settings.homepage.cardInvalid',
  HOMEPAGE_LINK_URL_INVALID: 'settings.homepage.linkUrlInvalid',
  HOMEPAGE_TOO_MANY_LINKS: 'settings.homepage.tooManyLinks',
};

const EMPTY_DRAFT: HomepageDraft = { ...DEFAULT_HOMEPAGE_SETTINGS, footerLinks: [], cards: [] };

interface HeaderFieldsProps {
  settings: HomepageDraft;
  disabled: boolean;
  onChange: (patch: Partial<HomepageDraft>) => void;
}

function HeaderFields({ settings, disabled, onChange }: HeaderFieldsProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  return (
    <SettingsSection title={t('settings.homepage.header')}>
      <div className="flex items-center gap-3">
        <Switch
          id={`${fieldId}-enabled`}
          checked={settings.enabled}
          disabled={disabled}
          onCheckedChange={(enabled) => { onChange({ enabled }); }}
        />
        <Label htmlFor={`${fieldId}-enabled`}>{t('settings.homepage.enabled')}</Label>
      </div>
      <div className="space-y-2">
        <Label htmlFor={`${fieldId}-tagline`}>{t('settings.homepage.tagline')}</Label>
        <Input
          id={`${fieldId}-tagline`}
          className={FIELD_WIDTH.wide}
          value={settings.tagline}
          maxLength={HOMEPAGE_TEXT_LIMITS.taglineLength}
          disabled={disabled}
          onChange={(event) => { onChange({ tagline: event.target.value }); }}
        />
      </div>
      <div className="space-y-2">
        <Label htmlFor={`${fieldId}-address`}>{t('settings.homepage.serverAddress')}</Label>
        <Input
          id={`${fieldId}-address`}
          className={`${FIELD_WIDTH.text} font-mono`}
          value={settings.serverAddress}
          placeholder={t('settings.homepage.serverAddressPlaceholder')}
          maxLength={HOMEPAGE_TEXT_LIMITS.serverAddressLength}
          spellCheck={false}
          autoCapitalize="off"
          autoCorrect="off"
          disabled={disabled}
          onChange={(event) => { onChange({ serverAddress: event.target.value.replace(WHITESPACE, '') }); }}
        />
      </div>
      <div className="flex items-center gap-3">
        <Switch
          id={`${fieldId}-players`}
          checked={settings.showPlayerCount}
          disabled={disabled}
          onCheckedChange={(showPlayerCount) => { onChange({ showPlayerCount }); }}
        />
        <Label htmlFor={`${fieldId}-players`}>{t('settings.homepage.showPlayerCount')}</Label>
      </div>
    </SettingsSection>
  );
}

export default function HomepageSettingsPage() {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const settings = useHomepageSettings();
  const saveSettings = useSaveHomepageSettings();
  const persisted = useMemo(() => (settings.data === undefined ? undefined : homepageDraftOf(settings.data)), [settings.data]);
  const draft = useVersionedSettingsDraft({
    persisted,
    fallback: EMPTY_DRAFT,
    save: async ({ expectedVersion, value }) => ({
      saved: homepageDraftOf(await saveSettings.mutateAsync({ expectedVersion, value: homepageSettingsOf(value) })),
    }),
    isValid: isHomepageDraftValid,
    describeRejection: rejectionTextOf(REJECTION_KEYS, t),
  });

  if (settings.data === undefined) return <SettingsLoadPlaceholder loads={[settings]} />;

  const change = (patch: Partial<HomepageDraft>) => {
    draft.update((current) => ({ ...current, ...patch }));
  };

  return (
    <SettingsDndProvider>
      <SettingsPageAction requiresModify={false}>
        <OpenHomepageButton />
      </SettingsPageAction>
      <SettingsSections>
        <HeaderFields settings={draft.value} disabled={!canModify} onChange={change} />
        <HomepageCardList
          cards={draft.value.cards}
          canModify={canModify}
          onChange={(update) => { draft.update((current) => ({ ...current, cards: update(current.cards) })); }}
        />
        <FooterLinkSettings
          links={draft.value.footerLinks}
          canModify={canModify}
          onChange={(update) => { draft.update((current) => ({ ...current, footerLinks: update(current.footerLinks) })); }}
        />
      </SettingsSections>
    </SettingsDndProvider>
  );
}
