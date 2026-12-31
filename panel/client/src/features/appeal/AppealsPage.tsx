import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { HomeLink } from '@/app/HomeLink';
import { useLocation } from 'wouter';
import { AppealSubmission } from '@/features/appeal/AppealSubmission';
import { ExistingAppealCard } from '@/features/appeal/ExistingAppealCard';
import { PunishmentLookup } from '@/features/appeal/PunishmentLookup';
import { PunishmentSummary } from '@/features/appeal/PunishmentSummary';
import { fetchPunishmentAppealInfo, type PublicPunishmentAppealInfo } from '@/features/appeal/appeals';
import { toast } from '@/components/ui/use-toast';
import { refusalText } from '@/api/refusal-messages';
import { toInAppPath } from '@/lib/utils';

interface FoundPunishment {
  readonly lookup: number;
  readonly info: PublicPunishmentAppealInfo;
  readonly offersForm: boolean;
}

const AppealsPage = () => {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const [found, setFound] = useState<FoundPunishment | null>(null);
  const [lookupFailure, setLookupFailure] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [email, setEmail] = useState('');

  const explainEnded = () => {
    toast({
      title: t('appeals.cannotAppealInactive'),
      description: t('appeals.cannotAppealInactiveDesc'),
      variant: 'destructive',
    });
  };

  const show = (info: PublicPunishmentAppealInfo) => {
    setFound((previous) => ({ lookup: (previous?.lookup ?? 0) + 1, info, offersForm: info.canAppeal }));
    if (info.canAppeal || info.existingAppeal !== null) return;
    if (!info.appealable) {
      toast({ title: t('appeals.cannotAppeal'), description: t('appeals.cannotAppealDesc'), variant: 'destructive' });
    } else if (!info.active) {
      explainEnded();
    } else {
      toast({ title: t('appeals.cannotAppeal'), description: t('appeals.alreadyAppealed'), variant: 'destructive' });
    }
  };

  const fail = (message: string) => {
    setFound(null);
    setLookupFailure(message);
  };

  const lookUp = async (punishmentId: string) => {
    setIsLoading(true);
    setLookupFailure(null);
    try {
      const lookup = await fetchPunishmentAppealInfo(punishmentId);
      switch (lookup.kind) {
        case 'notFound':
          fail(t('appeals.punishmentNotFound', { id: punishmentId }));
          break;
        case 'notStarted':
          fail(t('appeals.punishmentNotStarted'));
          break;
        case 'found':
          show(lookup.info);
          break;
      }
    } catch (error) {
      fail(refusalText(error, t, t('appeals.lookupFailed')));
    } finally {
      setIsLoading(false);
    }
  };

  const openCreatedAppeal = (punishmentId: string, publicUrl: string) => {
    if (publicUrl !== '') {
      navigate(toInAppPath(publicUrl));
      return;
    }
    void lookUp(punishmentId);
  };

  const existingAppeal = found?.info.existingAppeal ?? null;

  return (
    <div className="min-h-screen p-4 sm:p-6">
      <div className="max-w-2xl mx-auto">
        <HomeLink />
        <div className="space-y-6">
          <h1 data-modl="page-title" className="text-xl font-semibold">{t('appeals.title')}</h1>

          <PunishmentLookup
            failure={lookupFailure}
            found={found !== null}
            isLoading={isLoading}
            onEdit={() => { setLookupFailure(null); }}
            onLookUp={lookUp}
          />

          {found !== null && <PunishmentSummary info={found.info} />}

          {existingAppeal !== null && found?.offersForm !== true && <ExistingAppealCard appeal={existingAppeal} />}

          {found?.offersForm === true && (
            <AppealSubmission
              key={found.lookup}
              info={found.info}
              initialEmail={email}
              onEmailChange={setEmail}
              onCreated={(publicUrl) => {
                setFound({ ...found, offersForm: false });
                openCreatedAppeal(found.info.id, publicUrl);
              }}
              onPunishmentEnded={() => {
                setFound({ ...found, offersForm: false });
                explainEnded();
              }}
            />
          )}
        </div>
      </div>
    </div>
  );
};

export default AppealsPage;
