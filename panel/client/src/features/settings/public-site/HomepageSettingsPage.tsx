import { useId, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { Field } from '@/components/ui/Field';
import { Input } from '@/components/ui/Input';
import {
  DEFAULT_HOMEPAGE_SETTINGS,
  useHomepageSettings,
  useSaveHomepageSettings,
} from '@/features/homepage/homepage-settings';
import { HOMEPAGE_CARD_LIMITS, HOMEPAGE_TEXT_LIMITS } from '@/features/settings/limits';
import { FooterLinkList, type FooterLinkEditorState } from './FooterLinkList';
import { homepageDraftOf, homepageSettingsOf, isHomepageDraftValid, type HomepageDraft } from './homepage-draft';
import { HomepageCardList, type HomepageCardEditorState } from './HomepageCardList';
import { OpenHomepageButton } from './OpenPublicPageButton';
import { SwitchRow } from '../layout/SettingFields';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { FIELD_WIDTH, SettingsLoadPlaceholder, SettingsSection } from '../layout/SettingsSections';
import { SettingsTabs } from '../layout/SettingsTabs';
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

interface GeneralFieldsProps {
  settings: HomepageDraft;
  disabled: boolean;
  onChange: (patch: Partial<HomepageDraft>) => void;
}

function GeneralFields({ settings, disabled, onChange }: GeneralFieldsProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  return (
    <SettingsSection>
      <SwitchRow
        id={`${fieldId}-enabled`}
        label={t('settings.homepage.enabled')}
        checked={settings.enabled}
        disabled={disabled}
        onChange={(enabled) => { onChange({ enabled }); }}
      />
      <SwitchRow
        id={`${fieldId}-players`}
        label={t('settings.homepage.showPlayerCount')}
        checked={settings.showPlayerCount}
        disabled={disabled}
        onChange={(showPlayerCount) => { onChange({ showPlayerCount }); }}
      />
      <Field label={t('settings.homepage.tagline')}>
        {(control) => (
          <Input
            {...control}
            className={FIELD_WIDTH.wide}
            value={settings.tagline}
            maxLength={HOMEPAGE_TEXT_LIMITS.taglineLength}
            disabled={disabled}
            onChange={(event) => { onChange({ tagline: event.target.value }); }}
          />
        )}
      </Field>
      <Field label={t('settings.homepage.serverAddress')}>
        {(control) => (
          <Input
            {...control}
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
        )}
      </Field>
    </SettingsSection>
  );
}

export default function HomepageSettingsPage() {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const [cardEditor, setCardEditor] = useState<HomepageCardEditorState>({ mode: 'closed' });
  const [linkEditor, setLinkEditor] = useState<FooterLinkEditorState>({ mode: 'closed' });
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
  const { value } = draft;

  return (
    <SettingsDndProvider>
      <SettingsPageAction requiresModify={false}>
        <OpenHomepageButton />
      </SettingsPageAction>
      <SettingsTabs
        tabs={[
          {
            id: 'general',
            label: t('settings.groups.general'),
            content: <GeneralFields settings={value} disabled={!canModify} onChange={change} />,
          },
          {
            id: 'cards',
            label: t('settings.homepage.cards'),
            action: (
              <SettingsPageActionButton
                icon={Plus}
                label={t('settings.homepage.addNewCard')}
                lockedReason={value.cards.length >= HOMEPAGE_CARD_LIMITS.cards ? t('settings.needs.limit', { max: HOMEPAGE_CARD_LIMITS.cards }) : undefined}
                onClick={() => { setCardEditor({ mode: 'create' }); }}
              />
            ),
            content: (
              <HomepageCardList
                cards={value.cards}
                editor={cardEditor}
                onEditorChange={setCardEditor}
                onChange={(update) => { draft.update((current) => ({ ...current, cards: update(current.cards) })); }}
              />
            ),
          },
          {
            id: 'footer-links',
            label: t('settings.homepage.footerLinks'),
            action: (
              <SettingsPageActionButton
                icon={Plus}
                label={t('settings.homepage.addLink')}
                lockedReason={value.footerLinks.length >= HOMEPAGE_TEXT_LIMITS.footerLinks ? t('settings.needs.limit', { max: HOMEPAGE_TEXT_LIMITS.footerLinks }) : undefined}
                onClick={() => { setLinkEditor({ mode: 'create' }); }}
              />
            ),
            content: (
              <FooterLinkList
                links={value.footerLinks}
                editor={linkEditor}
                onEditorChange={setLinkEditor}
                onChange={(update) => { draft.update((current) => ({ ...current, footerLinks: update(current.footerLinks) })); }}
              />
            ),
          },
        ]}
      />
    </SettingsDndProvider>
  );
}
