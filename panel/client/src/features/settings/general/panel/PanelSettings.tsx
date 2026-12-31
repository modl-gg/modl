import { useTranslation } from 'react-i18next';
import { ApiKeySettings } from './ApiKeySettings';
import { PanelUrlInput } from './PanelUrlField';
import { DefaultLanguageField, ServerIconsField, ServerNameField } from './ServerIdentityFields';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../../layout/SettingsSections';
import { isPublicUrlValid, isServerNameValid } from '@/features/settings/general/panel/settings-identity';
import { usePanelIdentityDraft } from './use-general-settings-state';

function PanelIdentity() {
  const { t } = useTranslation();
  const { snapshot, load, draft, iconUpload, removeIcon, confirmationDialog } = usePanelIdentityDraft();
  const identity = draft.value;

  if (snapshot === undefined) return <SettingsLoadPlaceholder loads={[load]} />;

  return (
    <SettingsSection>
      <ServerNameField
        value={identity.serverDisplayName}
        onChange={(serverDisplayName) => { draft.update((current) => ({ ...current, serverDisplayName })); }}
        managed={snapshot.serverNameManaged}
        error={isServerNameValid(identity, snapshot) ? undefined : t('settings.general.serverNameRequired')}
      />
      <PanelUrlInput
        layout="wide"
        value={identity.publicUrl}
        onChange={(publicUrl) => { draft.update((current) => ({ ...current, publicUrl })); }}
        managedByConfig={snapshot.publicUrlManagedByConfig}
        invalid={!isPublicUrlValid(identity, snapshot)}
      />
      <DefaultLanguageField
        value={identity.defaultLanguage}
        onChange={(defaultLanguage) => { draft.update((current) => ({ ...current, defaultLanguage })); }}
      />
      <ServerIconsField
        iconUrls={{ homepage: identity.homepageIconUrl, panel: identity.panelIconUrl }}
        isUploading={iconUpload.isUploading}
        onUpload={(kind, file) => { void iconUpload.upload(kind, file); }}
        onRemove={removeIcon}
      />
      {confirmationDialog}
    </SettingsSection>
  );
}

export default function PanelSettings() {
  return (
    <SettingsSections>
      <PanelIdentity />
      <ApiKeySettings />
    </SettingsSections>
  );
}
