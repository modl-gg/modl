import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Eye, EyeOff, Loader2, RotateCcw } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { CopyIconButton } from '@/components/ui/CopyButton';
import { IconAction } from '@/components/ui/IconAction';
import { Notice } from '@/components/ui/Notice';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useCopyToClipboard } from '@/components/ui/use-copy-to-clipboard';
import { toast } from '@/components/ui/use-toast';
import { useApiKeySecret, useApiKeyStatus, useGenerateApiKey } from '@/features/settings/general/panel/general-settings';
import { WIKI_API_URL } from '@/lib/project-links';
import { cn } from '@/lib/utils';
import { SettingsLoadPlaceholder, SettingsSection } from '../../layout/SettingsSections';

const MASKED_API_KEY = '••••••••••••••••••••••••••••••••';

function ExistingApiKey({ managedByConfig }: { managedByConfig: boolean }) {
  const { t } = useTranslation();
  const { secret, fetchSecret } = useApiKeySecret();
  const generateApiKey = useGenerateApiKey();
  const confirmation = useConfirmation();
  const { copy, copiedValue } = useCopyToClipboard(t('settings.general.copyApiKeyFailed'));
  const [isKeyVisible, setIsKeyVisible] = useState(false);
  const [wasRotated, setWasRotated] = useState(false);

  const shownKey = isKeyVisible ? secret : null;

  const loadSecret = async (): Promise<string | null> => {
    try {
      return await fetchSecret();
    } catch {
      toast({ title: t('toast.error'), description: t('settings.page.revealApiKeyFailed'), variant: 'destructive' });
      return null;
    }
  };

  const toggleVisibility = async () => {
    setIsKeyVisible(!isKeyVisible && (await loadSecret()) !== null);
  };

  const prefetchSecret = () => {
    void fetchSecret().catch(() => undefined);
  };

  const copyKey = async (origin: Element) => {
    const key = await loadSecret();
    if (key) await copy(key, origin);
  };

  const regenerate = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.general.regenerateApiKeyTitle'),
      description: t('settings.general.regenerateApiKeyConfirm'),
      action: t('settings.general.regenerate'),
      destructive: true,
    });
    if (!confirmed) return;
    generateApiKey.mutate(undefined, {
      onSuccess: () => {
        setIsKeyVisible(true);
        setWasRotated(true);
      },
      onError: () => {
        toast({ title: t('toast.error'), description: t('settings.page.generateApiKeyFailed'), variant: 'destructive' });
      },
    });
  };

  return (
    <>
      <div className="flex items-center gap-2">
        <code className={cn('min-w-0 flex-1 rounded-md bg-field px-3 py-2 font-mono text-sm', shownKey === null ? 'overflow-hidden whitespace-nowrap' : 'break-all')}>
          {shownKey ?? MASKED_API_KEY}
        </code>
        <IconAction
          variant="secondary"
          icon={isKeyVisible ? EyeOff : Eye}
          label={t(isKeyVisible ? 'settings.general.hideApiKey' : 'settings.general.showApiKey')}
          onClick={() => { void toggleVisibility(); }}
        />
        <CopyIconButton
          copied={secret !== null && copiedValue === secret}
          label={t('settings.general.copyApiKey')}
          size="icon"
          className="h-9 w-9"
          onCopy={(origin) => { void copyKey(origin); }}
          onPointerEnter={prefetchSecret}
          onFocus={prefetchSecret}
        />
        {!managedByConfig && (
          <IconAction
            variant="secondary"
            icon={generateApiKey.isPending ? Loader2 : RotateCcw}
            iconClassName={generateApiKey.isPending ? 'animate-spin' : undefined}
            label={t('settings.general.regenerate')}
            disabled={generateApiKey.isPending}
            onClick={() => { void regenerate(); }}
          />
        )}
      </div>
      {wasRotated && (
        <Notice variant="warning" title={t('settings.general.apiKeyRotatedTitle')} announce>
          {t('settings.general.apiKeyRotatedDesc')}
        </Notice>
      )}
      {managedByConfig && <p className="text-label text-muted-foreground">{t('settings.general.apiKeyManagedDesc')}</p>}
      {confirmation.dialog}
    </>
  );
}

function MissingApiKey() {
  const { t } = useTranslation();
  const generateApiKey = useGenerateApiKey();
  const generate = () => {
    generateApiKey.mutate(undefined, {
      onError: () => {
        toast({ title: t('toast.error'), description: t('settings.page.generateApiKeyFailed'), variant: 'destructive' });
      },
    });
  };
  return (
    <Button variant="secondary" disabled={generateApiKey.isPending} onClick={generate}>
      {generateApiKey.isPending && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
      {t('settings.general.generateApiKey')}
    </Button>
  );
}

export function ApiKeySettings() {
  const { t } = useTranslation();
  const keyStatus = useApiKeyStatus(true);
  const status = keyStatus.data;

  const renderKey = () => {
    if (status === undefined) return <SettingsLoadPlaceholder loads={[keyStatus]} failureMessage={t('settings.general.apiKeyLoadFailed')} />;
    return status.exists ? <ExistingApiKey managedByConfig={status.managedByConfig} /> : <MissingApiKey />;
  };

  return (
    <SettingsSection
      title={t('settings.page.apiKey')}
      action={(
        <a href={WIKI_API_URL} target="_blank" rel="noopener noreferrer" className="text-label text-muted-foreground hover:text-foreground hover:underline">
          {t('settings.general.apiDocsLink')}
        </a>
      )}
    >
      {renderKey()}
    </SettingsSection>
  );
}
