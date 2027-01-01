import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { ProfileEmpty } from './ProfileEmpty';
import type { RecentRecords } from './use-recent-records';

interface ProfileRecordListProps<T> {
  readonly records: RecentRecords<T>;
  readonly noneText: string;
  readonly noneRecentText: string;
  readonly children: ReactNode;
  readonly more?: ReactNode;
}

export function ProfileRecordList<T>({ records, noneText, noneRecentText, children, more }: ProfileRecordListProps<T>) {
  const { t } = useTranslation();
  return (
    <div className="space-y-3">
      <div className="divide-y">{children}</div>
      {records.shown.length === 0 && <ProfileEmpty>{records.hasMore ? noneRecentText : noneText}</ProfileEmpty>}
      {records.hasMore && (
        <div className="flex justify-center">
          <Button variant="secondary" size="sm" onClick={records.showAll}>{t('player.showAllHistory')}</Button>
        </div>
      )}
      {records.isExpanded && more}
    </div>
  );
}
