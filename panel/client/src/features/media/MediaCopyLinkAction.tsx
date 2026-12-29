import type { MouseEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Check, Link2 } from 'lucide-react';
import { IconAction } from '@/components/ui/IconAction';
import { useCopyToClipboard } from '@/components/ui/use-copy-to-clipboard';

interface MediaCopyLinkActionProps {
  readonly panelLink: string;
  readonly onMouseDown?: (event: MouseEvent) => void;
}

export function MediaCopyLinkAction({ panelLink, onMouseDown }: MediaCopyLinkActionProps) {
  const { t } = useTranslation();
  const { copy, copiedValue } = useCopyToClipboard(t('media.copyLinkFailed'));
  const copied = copiedValue === panelLink;
  return (
    <IconAction
      icon={copied ? Check : Link2}
      label={copied ? t('common.copied') : t('media.copyLink')}
      {...(onMouseDown === undefined ? {} : { onMouseDown })}
      onClick={(event) => { void copy(panelLink, event.currentTarget); }}
    />
  );
}
