import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2, Upload } from 'lucide-react';
import { Field } from '@/components/ui/Field';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { TrashSolid } from '@/components/ui/solid-icons';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import type { ServerIconKind } from '@/features/settings/general/panel/general-settings';
import { SUPPORTED_LANGUAGES } from '@/lib/languages';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { SERVER_NAME_MAX_LENGTH } from '@/features/settings/limits';

export type ServerIconUrls = Record<ServerIconKind, string>;

interface ServerNameFieldProps {
  value: string;
  onChange: (value: string) => void;
  managed: boolean;
  error?: string | undefined;
}

export function ServerNameField({ value, onChange, managed, error }: ServerNameFieldProps) {
  const { t } = useTranslation();

  return (
    <Field
      layout="wide"
      label={t('settings.general.serverDisplayName')}
      error={error}
      managed={managed ? t('settings.general.serverNameManagedDesc') : null}
    >
      {(control) => (
        <Input
          {...control}
          placeholder={t('settings.general.serverDisplayNamePlaceholder')}
          value={value}
          maxLength={SERVER_NAME_MAX_LENGTH}
          onChange={(event) => { onChange(event.target.value); }}
          readOnly={managed}
        />
      )}
    </Field>
  );
}

interface DefaultLanguageFieldProps {
  value: string;
  onChange: (value: string) => void;
}

export function DefaultLanguageField({ value, onChange }: DefaultLanguageFieldProps) {
  const { t } = useTranslation();

  return (
    <Field layout="wide" label={t('settings.general.defaultLanguage')}>
      {(control) => (
        <Select value={value} onValueChange={onChange}>
          <SelectTrigger {...control}>
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {SUPPORTED_LANGUAGES.map((language) => (
              <SelectItem key={language.code} value={language.code}>{language.nativeName}</SelectItem>
            ))}
          </SelectContent>
        </Select>
      )}
    </Field>
  );
}

const SERVER_ICON_LABEL_KEYS: Record<ServerIconKind, string> = {
  homepage: 'settings.general.homepageIcon',
  panel: 'settings.general.panelIcon',
};

const SERVER_ICON_KINDS: readonly ServerIconKind[] = ['homepage', 'panel'];

interface ServerIconsFieldProps {
  iconUrls: ServerIconUrls;
  isUploading: (kind: ServerIconKind) => boolean;
  onUpload: (kind: ServerIconKind, file: File) => void;
  onRemove: (kind: ServerIconKind) => void;
}

interface ServerIconFieldProps extends Omit<ServerIconsFieldProps, 'iconUrls' | 'isUploading'> {
  kind: ServerIconKind;
  url: string;
  uploading: boolean;
}

function ServerIconField({ kind, url, uploading, onUpload, onRemove }: ServerIconFieldProps) {
  const { t } = useTranslation();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const confirmation = useConfirmation();
  const label = t(SERVER_ICON_LABEL_KEYS[kind]);

  const confirmRemove = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.general.removeIconTitle', { icon: label }),
      description: t('settings.general.removeIconDescription'),
      action: t('common.remove'),
      destructive: true,
    });
    if (confirmed) onRemove(kind);
  };

  return (
    <Field layout="wide" label={label}>
      {(control) => (
        <div className="flex items-center gap-2">
          <input
            {...control}
            ref={fileInputRef}
            type="file"
            accept="image/*"
            className="hidden"
            disabled={uploading}
            onChange={(event) => {
              const file = event.target.files?.[0];
              event.target.value = '';
              if (file) onUpload(kind, file);
            }}
          />
          <div className="mr-1 h-14 w-14 shrink-0 overflow-hidden rounded-lg bg-field">
            {url && <img src={url} alt={label} className="h-full w-full object-cover" />}
          </div>
          <IconAction
            icon={uploading ? Loader2 : Upload}
            iconClassName={uploading ? 'animate-spin' : undefined}
            variant="secondary"
            label={t('settings.general.uploadIcon', { icon: label })}
            disabled={uploading}
            onClick={() => fileInputRef.current?.click()}
          />
          {url && (
            <IconAction
              icon={TrashSolid}
              variant="secondary"
              destructive
              label={t('settings.general.removeIcon', { icon: label })}
              disabled={uploading}
              onClick={() => { void confirmRemove(); }}
            />
          )}
          {confirmation.dialog}
        </div>
      )}
    </Field>
  );
}

export function ServerIconsField({ iconUrls, isUploading, onUpload, onRemove }: ServerIconsFieldProps) {
  return (
    <>
      {SERVER_ICON_KINDS.map((kind) => (
        <ServerIconField
          key={kind}
          kind={kind}
          url={iconUrls[kind]}
          uploading={isUploading(kind)}
          onUpload={onUpload}
          onRemove={onRemove}
        />
      ))}
    </>
  );
}
