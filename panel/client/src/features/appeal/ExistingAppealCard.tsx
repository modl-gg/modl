import { useTranslation } from 'react-i18next';
import { Link } from 'wouter';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card';
import { StatusBanner } from '@/components/ui/StatusBanner';
import type { ExistingAppealSummary } from '@/features/appeal/appeals';
import { deriveAppealStatus, type NormalizedAppealStatus } from '@/features/ticket/ticket-enums';
import { formatDate } from '@/lib/time/date-utils';
import { DetailRow } from './DetailRow';

interface StatusStyle {
  readonly labelKey: string;
  readonly variant: 'success' | 'outline' | 'destructive' | 'default';
}

const STATUS_STYLES: Readonly<Record<NormalizedAppealStatus, StatusStyle>> = {
  open: { labelKey: 'appeals.state.open', variant: 'default' },
  under_review: { labelKey: 'appeals.state.underReview', variant: 'default' },
  pending_player_response: { labelKey: 'appeals.state.replyNeeded', variant: 'default' },
  approved: { labelKey: 'appeals.state.approved', variant: 'success' },
  rejected: { labelKey: 'appeals.state.rejected', variant: 'destructive' },
  closed: { labelKey: 'appeals.state.closed', variant: 'outline' },
};

export function ExistingAppealCard({ appeal }: { appeal: ExistingAppealSummary }) {
  const { t } = useTranslation();
  const status = deriveAppealStatus(appeal.appealWorkflowStatus, appeal.status);
  const style = STATUS_STYLES[status];

  return (
    <Card data-modl="appeal-status" className="shadow-card">
      <CardHeader>
        <CardTitle>{t('appeals.appealStatus')}</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="space-y-3">
          <DetailRow label={t('appeals.appealIdLabel')}>
            <span className="font-mono text-sm">{appeal.id}</span>
          </DetailRow>
          <DetailRow label={t('appeals.submittedLabel')}>
            <span className="text-sm">{formatDate(appeal.submittedDate)}</span>
          </DetailRow>
          <DetailRow label={t('appeals.statusLabel')}>
            <Badge variant={style.variant}>{t(style.labelKey)}</Badge>
          </DetailRow>
        </div>

        {status === 'pending_player_response' && (
          <StatusBanner variant="warning" title={t('appeals.replyNeeded')}>
            {t('appeals.replyNeededDesc')}
          </StatusBanner>
        )}
        {status === 'approved' && (
          <StatusBanner variant="success" title={t('appeals.appealApproved')}>
            {t('appeals.appealApprovedDesc')}
          </StatusBanner>
        )}

        <Button asChild variant="secondary" className="w-full">
          <Link href={`/ticket/${encodeURIComponent(appeal.id)}`}>{t('appeals.openAppeal')}</Link>
        </Button>
      </CardContent>
    </Card>
  );
}
