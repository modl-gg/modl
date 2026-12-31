import type { ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { openExternalUrl } from '@/lib/utils';

export interface LeavePrompt {
  readonly askToLeave: (address: string) => Promise<void>;
  readonly dialog: ReactElement | null;
}

export function useLeavePrompt(): LeavePrompt {
  const { t } = useTranslation();
  const { confirm, dialog } = useConfirmation();

  const askToLeave = async (address: string) => {
    const { href } = new URL(address, window.location.href);
    if (await confirm({ title: t('markdown.openLink'), description: href, action: t('markdown.openInNewTab') })) openExternalUrl(href);
  };

  return { askToLeave, dialog };
}
