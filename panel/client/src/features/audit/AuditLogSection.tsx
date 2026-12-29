import { useTranslation } from 'react-i18next';
import type { AuditLogEntry, useAuditLog } from '@/features/audit/audit';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { ChartEmpty } from './ChartKit';
import { ShowMoreRows } from './ShowMoreRows';

function AuditLogRow({ entry }: { readonly entry: AuditLogEntry }) {
  return (
    <li className="flex flex-wrap items-baseline gap-x-4 gap-y-1 py-2 text-sm">
      <span className="shrink-0 tabular-nums text-muted-foreground">{entry.created === null ? '--' : formatDateWithTime(entry.created)}</span>
      <span className="shrink-0 font-medium">{entry.source}</span>
      <span className="min-w-0 basis-full wrap-anywhere sm:flex-1 sm:basis-0">{entry.description}</span>
    </li>
  );
}

export function AuditLogSection({ log }: { readonly log: ReturnType<typeof useAuditLog> }) {
  const { t } = useTranslation();
  const entries = log.data ?? [];
  if (entries.length === 0) return <ChartEmpty>{t('common.noResults')}</ChartEmpty>;
  return (
    <div>
      <ul className="divide-y">
        {entries.map((entry) => <AuditLogRow key={entry.id} entry={entry} />)}
      </ul>
      <ShowMoreRows query={log} />
    </div>
  );
}
