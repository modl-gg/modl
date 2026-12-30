import { useState, type ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { useCheckOutcome, type CheckOutcome } from '@/features/settings/save/use-check-outcome';
import { useSaveFailureReporter } from '@/features/settings/save/save-failure';
import { useConfirmation, type ConfirmationRequest } from '@/components/ui/use-confirmation';
import { runConnectionFormStep } from './connection-form-step';

interface ConnectionFormOptions {
  readonly tested: unknown;
  readonly reset: () => void;
  readonly clearExtras?: () => void;
  readonly errorMessageKey: (error: unknown, fallbackKey: string) => string;
}

export interface ConnectionForm<TestResult> {
  readonly errorKey: string | null;
  readonly clearError: () => void;
  readonly dialog: ReactElement;
  readonly outcome: CheckOutcome<TestResult> | null;
  readonly runSave: (save: () => Promise<unknown>, fallbackKey: string) => Promise<boolean>;
  readonly runTest: (test: () => Promise<TestResult>) => Promise<void>;
  readonly runRemove: (question: ConfirmationRequest, remove: () => Promise<unknown>, fallbackKey: string) => Promise<void>;
  readonly resetAll: () => void;
}

export function useConnectionForm<TestResult>({ tested, reset, clearExtras, errorMessageKey }: ConnectionFormOptions): ConnectionForm<TestResult> {
  const { t } = useTranslation();
  const reportFailure = useSaveFailureReporter();
  const [errorKey, setErrorKey] = useState<string | null>(null);
  const confirmation = useConfirmation();
  const check = useCheckOutcome<TestResult>(JSON.stringify(tested));

  const clearError = () => { setErrorKey(null); };

  const resetAll = () => {
    clearError();
    reset();
    clearExtras?.();
  };

  const run = async (step: () => Promise<unknown>, showFailure: (error: unknown) => void) => runConnectionFormStep(
    step,
    { clearError, showFailure, clearForm: resetAll },
  );

  return {
    errorKey,
    clearError,
    dialog: confirmation.dialog,
    outcome: check.outcome,
    runSave: async (save, fallbackKey) => run(save, (error) => {
      reportFailure(error, (rejection) => t(errorMessageKey(rejection, fallbackKey)));
    }),
    runTest: async (test) => {
      clearError();
      await check.run(test);
    },
    runRemove: async (question, remove, fallbackKey) => {
      if (await confirmation.confirm(question)) {
        await run(remove, (error) => { setErrorKey(errorMessageKey(error, fallbackKey)); });
      }
    },
    resetAll,
  };
}
