import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { IconAction } from '@/components/ui/IconAction';
import { TrashSolid } from '@/components/ui/solid-icons';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { useAuth } from '@/app/session/use-auth';
import { useContinueGateActive } from '@/features/setup/use-before-continue';
import { useCreateMinecraftLinkCode, useUnlinkMinecraftAccount, type MinecraftLinkCode } from '@/features/auth/account';
import { useAccountSecurity } from '@/features/auth/sign-in';
import { useCredentialProof } from '@/features/auth/second-factor/use-credential-proof';
import { proofKindFor, type ProofFactors } from '@/features/auth/second-factor/reauthentication';
import { CredentialProofDialog } from '@/features/auth/second-factor/CredentialProofDialog';
import { useMinecraftLinkPolling } from '@/app/session/signed-in-profile';
import { formatCountdown, useSecondsRemaining } from '@/lib/time/use-seconds-remaining';
import { PlayerHead } from '@/features/player/PlayerHead';
import { CopyButton } from '@/components/ui/CopyButton';

function PendingLinkCode({ linkCode, secondsLeft, onCancel }: { linkCode: MinecraftLinkCode; secondsLeft: number; onCancel: () => void }) {
  const { t } = useTranslation();

  return (
    <>
      <div className="flex items-center gap-2">
        <code className="min-w-0 flex-1 break-all rounded-md bg-field px-3 py-2 font-mono text-sm">{linkCode.command}</code>
        <CopyButton
          value={linkCode.command}
          label={t('settings.minecraftAccount.copyCommand')}
          failureMessage={t('settings.minecraftAccount.copyFailed')}
        />
        <Button variant="ghost" size="sm" onClick={onCancel}>{t('common.cancel')}</Button>
      </div>
      <p className="text-label text-muted-foreground">{t('settings.minecraftAccount.runCommand')}</p>
      <p className="flex items-center gap-2 text-label text-muted-foreground">
        <Loader2 className="h-3 w-3 animate-spin" aria-hidden="true" />
        {t('settings.minecraftAccount.waiting', { time: formatCountdown(secondsLeft) })}
      </p>
    </>
  );
}

const MinecraftAccountSettings = () => {
  const { t } = useTranslation();
  const { user } = useAuth();
  const minecraftAccount = user?.minecraftAccount ?? null;
  const createLinkCode = useCreateMinecraftLinkCode();
  const { data: security } = useAccountSecurity();
  const unlinkAccount = useUnlinkMinecraftAccount();
  const confirmation = useConfirmation();
  const insideSetup = useContinueGateActive();
  const [linkCode, setLinkCode] = useState<MinecraftLinkCode | null>(null);
  const pendingLinkCode = minecraftAccount === null ? linkCode : null;
  const secondsLeft = useSecondsRemaining(pendingLinkCode?.expiresAt ?? null);
  const activeLinkCode = pendingLinkCode !== null && secondsLeft > 0 ? pendingLinkCode : null;
  const codeExpired = pendingLinkCode !== null && secondsLeft === 0;
  useMinecraftLinkPolling(activeLinkCode !== null);

  const showUnlinkFailed = () => {
    toast({ title: t('toast.error'), description: t('settings.minecraftAccount.unlinkFailed'), variant: 'destructive' });
  };

  const { run, request: proofRequest } = useCredentialProof(() => {
    toast({ title: t('toast.error'), description: t('settings.minecraftAccount.createCodeFailed'), variant: 'destructive' });
  });

  const startLinking = (factors: ProofFactors) => {
    void run(proofKindFor('add-credential', factors), async (proof) => {
      setLinkCode(await createLinkCode.mutateAsync(proof));
    });
  };

  const unlink = async () => {
    const confirmed = await confirmation.confirm({
      title: t('settings.minecraftAccount.unlinkTitle'),
      description: t('settings.minecraftAccount.unlinkDesc'),
      action: t('settings.minecraftAccount.unlink'),
      destructive: true,
    });
    if (!confirmed) return;
    unlinkAccount.mutate(undefined, {
      onSuccess: () => {
        setLinkCode(null);
      },
      onError: showUnlinkFailed,
    });
  };

  const renderBody = () => {
    if (minecraftAccount) {
      return (
        <div className="flex items-center gap-3">
          <PlayerHead uuid={minecraftAccount.uuid} />
          <p className="min-w-0 truncate text-sm">{minecraftAccount.username || t('common.unknown')}</p>
          <IconAction
            variant="secondary"
            icon={TrashSolid}
            className="ml-auto"
            label={t('settings.minecraftAccount.unlink')}
            destructive
            disabled={unlinkAccount.isPending}
            onClick={() => { void unlink(); }}
          />
        </div>
      );
    }

    if (activeLinkCode !== null) {
      return <PendingLinkCode linkCode={activeLinkCode} secondsLeft={secondsLeft} onCancel={() => { setLinkCode(null); }} />;
    }

    return (
      <>
        <div>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => { if (security) startLinking(security); }}
            disabled={createLinkCode.isPending || !security}
          >
            {createLinkCode.isPending && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
            {t('settings.minecraftAccount.link')}
          </Button>
        </div>
        {(codeExpired || !insideSetup) && (
          <p className="text-label text-muted-foreground">{t(codeExpired ? 'settings.minecraftAccount.codeExpired' : 'settings.minecraftAccount.description')}</p>
        )}
      </>
    );
  };

  return (
    <>
      {renderBody()}
      {confirmation.dialog}
      <CredentialProofDialog request={proofRequest} />
    </>
  );
};

export default MinecraftAccountSettings;
