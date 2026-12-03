import { useTranslation } from 'react-i18next';
import { Badge } from '@/components/ui/badge';
import { ActionIcon } from './ActionIcon';
import { actionBadgeOf } from './ticket-action-badge';

export function ActionBadge({ action }: { action: string }) {
  const { t } = useTranslation();
  const badge = actionBadgeOf(action, t);
  return (
    <Badge variant={badge.variant} className="gap-1">
      <ActionIcon kind={badge.icon} className="h-3 w-3" />
      {badge.text}
    </Badge>
  );
}
