import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { toastFailure } from '@/api/failure-toast';
import { apiFieldViolations } from '@/api/http-error';
import { refusalText } from '@/api/refusal-messages';
import { toast } from '@/components/ui/use-toast';
import { AppealCodeCard } from '@/features/appeal/AppealCodeCard';
import { AppealForm } from '@/features/appeal/AppealForm';
import {
  isAppealCodeExpiredError,
  isAppealCodeNotNeededError,
  isAppealCodeRequiredError,
  isPunishmentNotActiveError,
  useCreateAppeal,
  useRequestAppealCode,
  type AppealCodeOffer,
  type CreateAppealInput,
  type PublicPunishmentAppealInfo,
} from '@/features/appeal/appeals';

interface FilledAppeal {
  readonly appeal: CreateAppealInput;
  readonly onRefusedAnswers: (error: unknown) => void;
}

interface CodeStep extends FilledAppeal {
  readonly offer: AppealCodeOffer;
  readonly round: number;
}

interface AppealSubmissionProps {
  readonly info: PublicPunishmentAppealInfo;
  readonly initialEmail: string;
  readonly onEmailChange: (email: string) => void;
  readonly onCreated: (publicUrl: string) => void;
  readonly onPunishmentEnded: () => void;
}

export function AppealSubmission({ info, initialEmail, onEmailChange, onCreated, onPunishmentEnded }: AppealSubmissionProps) {
  const { t } = useTranslation();
  const createAppeal = useCreateAppeal();
  const requestCode = useRequestAppealCode();
  const [codeStep, setCodeStep] = useState<CodeStep | null>(null);

  const failureText = (error: unknown) => refusalText(error, t, t('appeals.submitFailed'));

  const showFailure = (error: unknown) => {
    if (isPunishmentNotActiveError(error)) {
      onPunishmentEnded();
      return;
    }
    toastFailure(error, { title: t('appeals.error'), description: failureText(error) });
  };

  const askForCode = (filled: FilledAppeal) => {
    requestCode.mutate(filled.appeal.punishmentId, {
      onSuccess: (offer) => {
        createAppeal.reset();
        setCodeStep((previous) => ({ ...filled, offer, round: (previous?.round ?? 0) + 1 }));
      },
      onError: (error) => {
        if (isAppealCodeNotNeededError(error)) send(filled);
        else showFailure(error);
      },
    });
  };

  const closeCodeStep = () => {
    createAppeal.reset();
    setCodeStep(null);
  };

  const send = (filled: FilledAppeal, code?: string) => {
    createAppeal.mutate(code === undefined ? filled.appeal : { ...filled.appeal, code }, {
      onSuccess: (created) => {
        toast({ title: t('appeals.appealSubmitted'), description: t('appeals.appealSubmittedDesc', { id: info.id }) });
        onCreated(created.publicUrl);
      },
      onError: (error) => {
        if (isAppealCodeRequiredError(error)) {
          askForCode(filled);
        } else if (apiFieldViolations(error).length > 0) {
          closeCodeStep();
          filled.onRefusedAnswers(error);
        } else if (code === undefined || isPunishmentNotActiveError(error)) {
          showFailure(error);
        }
      },
    });
  };

  return (
    <>
      {codeStep !== null && (
        <AppealCodeCard
          key={codeStep.round}
          offer={codeStep.offer}
          refusedAsExpired={isAppealCodeExpiredError(createAppeal.error)}
          failure={createAppeal.error === null ? null : failureText(createAppeal.error)}
          isSending={createAppeal.isPending}
          isRenewing={requestCode.isPending}
          onEdit={createAppeal.reset}
          onSend={(code) => { send(codeStep, code); }}
          onRenew={() => { askForCode(codeStep); }}
          onBack={closeCodeStep}
        />
      )}
      <AppealForm
        info={info}
        initialEmail={initialEmail}
        onEmailChange={onEmailChange}
        hidden={codeStep !== null}
        isSending={createAppeal.isPending || requestCode.isPending}
        onSubmit={(appeal, onRefusedAnswers) => {
          const filled = { appeal, onRefusedAnswers };
          if (info.codeRequired) askForCode(filled);
          else send(filled);
        }}
      />
    </>
  );
}
