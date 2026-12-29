import { useTranslation } from 'react-i18next';
import { Badge } from '@/components/ui/Badge';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card';
import type { PublicPunishmentAppealInfo } from '@/features/appeal/appeals';
import { formatDate } from '@/lib/time/date-utils';
import { DetailRow } from './DetailRow';

function dateText(date: Date | null, fallback: string): string {
  return date === null ? fallback : formatDate(date.toISOString());
}

export function PunishmentSummary({ info }: { info: PublicPunishmentAppealInfo }) {
  const { t } = useTranslation();
  return (
    <Card data-modl="appeal-punishment" className="shadow-card">
      <CardHeader>
        <CardTitle>{t('appeals.punishmentInformation')}</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <DetailRow label={t('appeals.punishmentIdLabel')}>
          <span className="font-mono text-sm text-right wrap-anywhere">{info.id}</span>
        </DetailRow>
        <DetailRow label={t('appeals.typeLabel')}>
          <span className="text-sm">{info.type}</span>
        </DetailRow>
        <DetailRow label={t('appeals.dateLabel')}>
          <span className="text-sm">{dateText(info.issued, t('common.unknown'))}</span>
        </DetailRow>
        <DetailRow label={t('appeals.statusLabel')}>
          <Badge variant={info.active ? 'destructive' : 'secondary'}>
            {info.active ? t('status.active') : t('status.expired')}
          </Badge>
        </DetailRow>
        <DetailRow label={t('appeals.expires')}>
          <span className="text-sm">{dateText(info.expires, t('punishment.permanent'))}</span>
        </DetailRow>
      </CardContent>
    </Card>
  );
}
