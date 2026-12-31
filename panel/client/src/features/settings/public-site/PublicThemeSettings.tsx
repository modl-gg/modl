import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2, RotateCcw, Upload, X } from 'lucide-react';
import { usePermissions } from '@/app/session/use-permissions';
import { Field } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { TrashSolid } from '@/components/ui/solid-icons';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { usePublicThemeSettings, useSavePublicTheme, useUploadThemeBackground } from '@/features/public-theme/use-public-theme-settings';
import { describeError } from '@/api/http-error';
import {
  DEFAULT_PUBLIC_THEME,
  DEFAULT_THEME_COLORS,
  PUBLIC_FONT_IDS,
  PUBLIC_RADIUS_IDS,
  PUBLIC_SCHEME_DEFAULTS,
  isHexColor,
  tripletToHex,
  type PublicFontId,
  type PublicRadiusId,
  type PublicSchemeDefault,
  type PublicTheme,
} from '@/features/public-theme/public-theme';
import { sameValue } from '@/features/settings/save/settings-save-model';
import { OpenPublicSiteButton } from './OpenPublicPageButton';
import { SettingsPageAction, SettingsPageActionButton, useSettingsPageCanModify } from '../layout/SettingsPageFrame';
import { SettingsLoadPlaceholder, SettingsSection, SettingsSections } from '../layout/SettingsSections';
import { SettingsTabs } from '../layout/SettingsTabs';
import { CustomCssTab } from './CustomCssTab';
import { PublicThemePreview } from './PublicThemePreview';
import { rejectionTextOf } from '../save/rejection-text';
import { useVersionedSettingsDraft } from '../save/use-settings-draft';

type ThemeColorKey = 'primaryColor' | 'accentColor' | 'backgroundColor';

const COLOR_FIELDS: readonly { key: ThemeColorKey; labelKey: string; fallback: string }[] = [
  { key: 'primaryColor', labelKey: 'settings.theme.primaryColor', fallback: tripletToHex(DEFAULT_THEME_COLORS.primary) },
  { key: 'accentColor', labelKey: 'settings.theme.accentColor', fallback: tripletToHex(DEFAULT_THEME_COLORS.accent) },
  { key: 'backgroundColor', labelKey: 'settings.theme.backgroundColor', fallback: tripletToHex(DEFAULT_THEME_COLORS.background) },
];

const FONT_LABEL_KEYS: Readonly<Record<PublicFontId, string>> = {
  system: 'settings.theme.fonts.system',
  inter: 'settings.theme.fonts.inter',
  nunito: 'settings.theme.fonts.nunito',
  lora: 'settings.theme.fonts.lora',
  'space-grotesk': 'settings.theme.fonts.spaceGrotesk',
};

const RADIUS_LABEL_KEYS: Readonly<Record<PublicRadiusId, string>> = {
  none: 'settings.theme.radii.none',
  small: 'settings.theme.radii.small',
  medium: 'settings.theme.radii.medium',
  large: 'settings.theme.radii.large',
};

const SCHEME_LABEL_KEYS: Readonly<Record<PublicSchemeDefault, string>> = {
  system: 'settings.theme.schemes.system',
  light: 'settings.theme.schemes.light',
  dark: 'settings.theme.schemes.dark',
};

const REJECTION_KEYS: Readonly<Record<string, string>> = {
  THEME_COLOR_INVALID: 'settings.theme.colorInvalid',
  THEME_BACKGROUND_IMAGE_INVALID: 'settings.theme.backgroundImageInvalid',
};

const IMAGE_TYPES = 'image/png,image/jpeg,image/gif,image/apng,image/webp';

function isColorDraft(value: string): boolean {
  return value === '' || isHexColor(value.trim());
}

function withColor(theme: PublicTheme, key: ThemeColorKey, value: string): PublicTheme {
  const next = { ...theme };
  next[key] = value;
  return next;
}

function isSavableTheme(theme: PublicTheme): boolean {
  return COLOR_FIELDS.every(({ key }) => isColorDraft(theme[key]));
}

interface ColorFieldProps {
  label: string;
  value: string;
  fallback: string;
  disabled: boolean;
  onChange: (value: string) => void;
}

function ColorField({ label, value, fallback, disabled, onChange }: ColorFieldProps) {
  const { t } = useTranslation();
  return (
    <Field layout="row" label={label} error={isColorDraft(value) ? undefined : t('settings.theme.colorInvalid')}>
      {(control) => (
        <div className="flex items-center gap-2">
          {value !== '' && !disabled && (
            <IconAction icon={X} label={t('settings.theme.useDefault')} onClick={() => { onChange(''); }} />
          )}
          <input
            type="color"
            aria-label={label}
            value={isHexColor(value.trim()) ? value.trim().toLowerCase() : fallback}
            disabled={disabled}
            onChange={(event) => { onChange(event.target.value); }}
            className="h-10 w-12 shrink-0 cursor-pointer rounded-md bg-field p-1 disabled:cursor-not-allowed disabled:opacity-50"
          />
          <Input
            {...control}
            value={value}
            placeholder={fallback}
            spellCheck={false}
            maxLength={7}
            disabled={disabled}
            onChange={(event) => { onChange(event.target.value); }}
            className="w-28 font-mono"
          />
        </div>
      )}
    </Field>
  );
}

interface BackgroundImageFieldProps {
  url: string;
  disabled: boolean;
  onChange: (url: string) => void;
}

function BackgroundImageField({ url, disabled, onChange }: BackgroundImageFieldProps) {
  const { t } = useTranslation();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const upload = useUploadThemeBackground();
  const confirmation = useConfirmation();
  const label = t('settings.theme.backgroundImage');

  const uploadFile = async (file: File) => {
    try {
      onChange(await upload.mutateAsync(file));
    } catch (error) {
      toast({ title: t('settings.page.uploadFailed'), description: describeError(error, t('settings.page.uploadFailedDesc')), variant: 'destructive' });
    }
  };

  const confirmRemove = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.theme.removeImageTitle'),
      description: t('settings.theme.removeImageDescription'),
      action: t('common.remove'),
      destructive: true,
    });
    if (confirmed) onChange('');
  };

  return (
    <div className="flex min-h-10 items-center justify-between gap-4">
      <span className="text-sm font-medium">{label}</span>
      <div className="flex items-center gap-2">
        <input
          ref={fileInputRef}
          type="file"
          accept={IMAGE_TYPES}
          className="hidden"
          aria-label={label}
          onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = '';
            if (file) void uploadFile(file);
          }}
        />
        {url !== '' && <img src={url} alt={label} className="h-14 w-24 rounded-md object-cover" />}
        <IconAction
          variant="secondary"
          icon={upload.isPending ? Loader2 : Upload}
          iconClassName={upload.isPending ? 'animate-spin' : undefined}
          label={t('common.upload')}
          disabled={disabled || upload.isPending}
          onClick={() => fileInputRef.current?.click()}
        />
        {url !== '' && (
          <IconAction
            variant="secondary"
            icon={TrashSolid}
            label={t('common.remove')}
            destructive
            disabled={disabled || upload.isPending}
            onClick={() => { void confirmRemove(); }}
          />
        )}
      </div>
      {confirmation.dialog}
    </div>
  );
}

interface ChoiceFieldProps<Choice extends string> {
  label: string;
  value: Choice;
  choices: readonly Choice[];
  choiceLabel: (choice: Choice) => string;
  disabled: boolean;
  onChange: (value: Choice) => void;
}

function ChoiceField<Choice extends string>({ label, value, choices, choiceLabel, disabled, onChange }: ChoiceFieldProps<Choice>) {
  return (
    <Field layout="row" label={label}>
      {(control) => (
        <Select
          value={value}
          disabled={disabled}
          onValueChange={(next) => {
            const choice = choices.find((candidate) => candidate === next);
            if (choice !== undefined) onChange(choice);
          }}
        >
          <SelectTrigger {...control} className="w-48">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {choices.map((choice) => <SelectItem key={choice} value={choice}>{choiceLabel(choice)}</SelectItem>)}
          </SelectContent>
        </Select>
      )}
    </Field>
  );
}

interface ThemeFieldsProps {
  theme: PublicTheme;
  disabled: boolean;
  onChange: (update: (theme: PublicTheme) => PublicTheme) => void;
}

function ThemeFields({ theme, disabled, onChange }: ThemeFieldsProps) {
  const { t } = useTranslation();
  const change = (patch: Partial<PublicTheme>) => { onChange((current) => ({ ...current, ...patch })); };
  return (
    <div className="space-y-8">
      <PublicThemePreview theme={theme} />
      <SettingsSections>
        <SettingsSection title={t('settings.theme.colors')}>
          {COLOR_FIELDS.map(({ key, labelKey, fallback }) => (
            <ColorField
              key={key}
              label={t(labelKey)}
              value={theme[key]}
              fallback={fallback}
              disabled={disabled}
              onChange={(value) => { onChange((current) => withColor(current, key, value)); }}
            />
          ))}
          <BackgroundImageField url={theme.backgroundImageUrl} disabled={disabled} onChange={(backgroundImageUrl) => { change({ backgroundImageUrl }); }} />
        </SettingsSection>
        <SettingsSection title={t('settings.theme.style')}>
          <ChoiceField
            label={t('settings.theme.font')}
            value={theme.font}
            choices={PUBLIC_FONT_IDS}
            choiceLabel={(font) => t(FONT_LABEL_KEYS[font])}
            disabled={disabled}
            onChange={(font) => { change({ font }); }}
          />
          <ChoiceField
            label={t('settings.theme.radius')}
            value={theme.radius}
            choices={PUBLIC_RADIUS_IDS}
            choiceLabel={(radius) => t(RADIUS_LABEL_KEYS[radius])}
            disabled={disabled}
            onChange={(radius) => { change({ radius }); }}
          />
          <ChoiceField
            label={t('settings.theme.colorScheme')}
            value={theme.colorScheme}
            choices={PUBLIC_SCHEME_DEFAULTS}
            choiceLabel={(scheme) => t(SCHEME_LABEL_KEYS[scheme])}
            disabled={disabled}
            onChange={(colorScheme) => { change({ colorScheme }); }}
          />
        </SettingsSection>
      </SettingsSections>
    </div>
  );
}

const PublicThemeSettings = () => {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const { settingsAccess } = usePermissions();
  const settings = usePublicThemeSettings();
  const saveTheme = useSavePublicTheme();
  const confirmation = useConfirmation();
  const draft = useVersionedSettingsDraft({
    persisted: settings.data,
    fallback: DEFAULT_PUBLIC_THEME,
    save: async (write) => ({ saved: await saveTheme.mutateAsync(write) }),
    isValid: isSavableTheme,
    describeRejection: rejectionTextOf(REJECTION_KEYS, t),
  });

  if (settings.data === undefined) return <SettingsLoadPlaceholder loads={[settings]} />;

  const theme = draft.value;
  const confirmReset = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.theme.resetTitle'),
      description: t('settings.theme.resetDescription'),
      action: t('common.reset'),
      destructive: true,
    });
    if (confirmed) draft.update(DEFAULT_PUBLIC_THEME);
  };

  const fields = <ThemeFields theme={theme} disabled={!canModify} onChange={draft.update} />;
  const resetAction = (
    <SettingsPageActionButton
      icon={RotateCcw}
      label={t('settings.theme.resetDefaults')}
      lockedReason={sameValue(theme, DEFAULT_PUBLIC_THEME) ? t('settings.needs.defaultTheme') : undefined}
      onClick={() => { void confirmReset(); }}
    />
  );

  return (
    <>
      <SettingsPageAction requiresModify={false}>
        <OpenPublicSiteButton />
      </SettingsPageAction>
      {settingsAccess.isSuperAdmin ? (
        <SettingsTabs
          tabs={[
            { id: 'theme', label: t('settings.pages.theme'), invalid: !draft.isValid, action: resetAction, content: fields },
            { id: 'custom-css', label: t('settings.pages.customCss'), content: <CustomCssTab /> },
          ]}
        />
      ) : (
        <>
          <SettingsPageAction>{resetAction}</SettingsPageAction>
          {fields}
        </>
      )}
      {confirmation.dialog}
    </>
  );
};

export default PublicThemeSettings;
