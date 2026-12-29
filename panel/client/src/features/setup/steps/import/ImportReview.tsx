import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { Checkbox } from '@/components/ui/Checkbox';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import { RadioGroup, RadioGroupItem } from '@/components/ui/RadioGroup';
import {
  useHostedImportPreview,
  useHostedImportStaff,
  useStartImport,
  type ImportPreviewView,
  type ImportState,
  type RetentionChoiceId,
  type RetentionOption,
} from '@/features/setup/steps/import/hosted-import';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { formatFileSize } from '@/lib/file-utils';
import { StepLoadState } from '../StepLoadState';
import { ImportIssues, ImportTotals } from './ImportIssues';
import { importFailureKey } from './import-failure';
import { useImportDiscard } from './use-import-discard';

const BLOCKED_KEYS: Readonly<Record<string, string>> = {
  invalidEmail: 'pages.setup.import.staff.blockedInvalidEmail',
  duplicateEmail: 'pages.setup.import.staff.blockedDuplicateEmail',
  owner: 'pages.setup.import.staff.blockedOwner',
};

function isRetentionChoice(value: string): value is RetentionChoiceId {
  return value === 'keepHistory' || value === 'standard';
}

function RetentionChoice({ options, value, onChange }: {
  options: readonly RetentionOption[];
  value: RetentionChoiceId | null;
  onChange: (choice: RetentionChoiceId) => void;
}) {
  const { t } = useTranslation();
  return (
    <fieldset className="space-y-2">
      <legend className="text-sm font-medium">{t('pages.setup.import.retention.title')}</legend>
      <RadioGroup value={value ?? ''} onValueChange={(next) => { if (isRetentionChoice(next)) onChange(next); }}>
        {options.map((option) => (
          <div key={option.choice} className="flex items-start gap-2 rounded-md border p-3">
            <RadioGroupItem id={`retention-${option.choice}`} value={option.choice} />
            <Label htmlFor={`retention-${option.choice}`} className="space-y-1">
              <span className="block font-medium">
                {t(option.choice === 'keepHistory' ? 'pages.setup.import.retention.keep' : 'pages.setup.import.retention.standard')}
              </span>
              <span className="block text-xs text-muted-foreground">
                {t('pages.setup.import.retention.days', { chat: option.chatLogDays, audit: option.auditLogDays })}
              </span>
              <span className="block text-xs text-muted-foreground">
                {option.replayRetentionEnabled
                  ? t('pages.setup.import.retention.replayDays', { count: option.replayDays })
                  : t('pages.setup.import.retention.untilDeleted')}
              </span>
              <span className="block text-xs text-muted-foreground">
                {t('pages.setup.import.retention.space', { size: formatFileSize(option.requiredBytes) })}
              </span>
              <span className="block text-xs text-muted-foreground">
                {t(option.keepsIpHistory ? 'pages.setup.import.retention.ipKept' : 'pages.setup.import.retention.ipStandard')}
              </span>
              {option.rowsNotKept + option.replaysNotKept > 0 && (
                <span className="block text-xs text-muted-foreground">
                  {t('pages.setup.import.retention.notKept', { count: option.rowsNotKept + option.replaysNotKept })}
                </span>
              )}
            </Label>
          </div>
        ))}
      </RadioGroup>
    </fieldset>
  );
}

function StaffSelection({ importId, preview, selected, onChange }: {
  importId: string;
  preview: ImportPreviewView;
  selected: ReadonlySet<string>;
  onChange: (next: Set<string>) => void;
}) {
  const { t } = useTranslation();
  const staff = useHostedImportStaff(importId, preview.staffTotal > 0);
  const toggle = (sourceId: string, checked: boolean) => {
    const next = new Set(selected);
    if (checked) next.add(sourceId);
    else next.delete(sourceId);
    onChange(next);
  };

  if (preview.staffTotal === 0) return null;
  const title = <legend className="text-sm font-medium">{t('pages.setup.import.staff.title')}</legend>;
  if (staff.data === undefined) {
    return (
      <fieldset className="space-y-2">
        {title}
        <StepLoadState isError={staff.isLoadingError} onRetry={() => { void staff.refetch(); }} />
      </fieldset>
    );
  }
  const candidates = staff.data;
  const selectable = candidates.filter((candidate) => candidate.selectable);
  return (
    <fieldset className="space-y-2">
      {title}
      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="secondary" size="sm" disabled={staff.hasNextPage}
          onClick={() => onChange(new Set([...selected, ...selectable.map((candidate) => candidate.sourceId)]))}>
          {t('pages.setup.import.staff.selectAll')}
        </Button>
        <Button type="button" variant="secondary" size="sm" onClick={() => onChange(new Set())}>
          {t('pages.setup.import.staff.selectNone')}
        </Button>
        <span className="self-center text-xs text-muted-foreground">{t('pages.setup.import.staff.selected', { count: selected.size })}</span>
      </div>
      <ul className="space-y-1">
        {candidates.map((candidate) => (
          <li key={candidate.sourceId} className="flex items-start gap-2 rounded-md border p-2 text-sm">
            <Checkbox id={`staff-${candidate.sourceId}`} disabled={!candidate.selectable} checked={selected.has(candidate.sourceId)}
              onCheckedChange={(checked) => toggle(candidate.sourceId, checked === true)} />
            <Label htmlFor={`staff-${candidate.sourceId}`} className="min-w-0 space-y-0.5">
              <span className="block font-medium">{candidate.username === '' ? candidate.email : `${candidate.username} (${candidate.email})`}</span>
              <span className="block text-xs text-muted-foreground">
                {t('pages.setup.import.staff.roleLine', {
                  role: candidate.roleName === '' ? t('pages.setup.import.staff.noRole') : candidate.roleName,
                  count: candidate.permissions.length,
                })}
              </span>
              {candidate.minecraftUsername !== '' && (
                <span className="block text-xs text-muted-foreground">{t('pages.setup.import.staff.minecraft', { name: candidate.minecraftUsername })}</span>
              )}
              {!candidate.selectable && (
                <span className="block text-xs text-warning">{t(BLOCKED_KEYS[candidate.blockedCode] ?? 'pages.setup.import.staff.blocked')}</span>
              )}
            </Label>
          </li>
        ))}
      </ul>
      {staff.hasNextPage && (
        <Button type="button" variant="ghost" size="sm" disabled={staff.isFetchingNextPage}
          onClick={() => { void staff.fetchNextPage(); }}>
          {t('pages.setup.import.staff.loadMore')}
        </Button>
      )}
    </fieldset>
  );
}

export function ImportReview({ state }: { state: ImportState }) {
  const { t } = useTranslation();
  const preview = useHostedImportPreview(state.importId, true);
  const start = useStartImport();
  const discard = useImportDiscard(state.importId);
  const [retention, setRetention] = useState<RetentionChoiceId | null>(null);
  const [selected, setSelected] = useState<Set<string>>(() => new Set());
  const [mergeOwner, setMergeOwner] = useState(false);
  const [confirmed, setConfirmed] = useState(false);

  if (preview.data === undefined) {
    return <StepLoadState isError={preview.isLoadingError} onRetry={() => { void preview.refetch(); }} />;
  }
  const view = preview.data;
  const diskShort = view.availableBytes < (view.retention.find((option) => option.choice === retention)?.requiredBytes ?? 0);
  const canStart = retention !== null && confirmed && !diskShort && !start.isPending;
  const startFailureKey = importFailureKey(start.error);

  const begin = () => {
    if (retention === null) return;
    start.mutate({ importId: state.importId, staffIds: [...selected], mergeArchivedOwner: mergeOwner, retention });
  };

  return (
    <div className="space-y-5">
      <div className="space-y-1">
        <h3 className="text-sm font-medium">{t('pages.setup.import.review.title')}</h3>
        <p className="text-sm text-muted-foreground">
          {t('pages.setup.import.review.source', { name: view.serverName === '' ? view.subdomain : view.serverName })}
        </p>
        {view.exportedAt !== null && (
          <p className="text-xs text-muted-foreground">{t('pages.setup.import.review.exportedAt', { date: formatDateWithTime(view.exportedAt) })}</p>
        )}
      </div>
      <ImportTotals counts={view.counts} />
      <ImportIssues issues={view.issues} />
      <Notice variant="warning">{t('pages.setup.import.review.replaces')}</Notice>
      {!view.ownerEmailsMatch && (
        <div className="space-y-2">
          <p className="text-sm">{t('pages.setup.import.owner.different', { archived: view.archivedOwnerEmail, local: view.localOwnerEmail })}</p>
          {view.archivedOwnerHasStaffRecord && (
            <div className="flex items-start gap-2">
              <Checkbox id="import-merge-owner" checked={mergeOwner} onCheckedChange={(checked) => setMergeOwner(checked === true)} />
              <Label htmlFor="import-merge-owner" className="space-y-0.5">
                <span className="block">{t('pages.setup.import.owner.merge', { email: view.archivedOwnerEmail })}</span>
                <span className="block text-xs text-muted-foreground">{t('pages.setup.import.owner.mergeDesc')}</span>
              </Label>
            </div>
          )}
        </div>
      )}
      {view.archivedOwnerMinecraftUsername !== '' && (
        <p className="text-xs text-muted-foreground">{t('pages.setup.import.owner.minecraftHint', { name: view.archivedOwnerMinecraftUsername })}</p>
      )}
      <StaffSelection importId={state.importId} preview={view} selected={selected} onChange={setSelected} />
      <RetentionChoice options={view.retention} value={retention} onChange={setRetention} />
      <p className="text-xs text-muted-foreground">{t('pages.setup.import.review.disk', { size: formatFileSize(view.availableBytes) })}</p>
      {diskShort && <Notice variant="error">{t('pages.setup.import.review.diskShort')}</Notice>}
      <div className="flex items-start gap-2">
        <Checkbox id="import-confirm" checked={confirmed} onCheckedChange={(checked) => setConfirmed(checked === true)} />
        <Label htmlFor="import-confirm">{t('pages.setup.import.review.confirm')}</Label>
      </div>
      <p className="text-xs text-muted-foreground">{t('pages.setup.import.trustWarning')}</p>
      {startFailureKey !== null && <Notice variant="error" announce>{t(startFailureKey)}</Notice>}
      <div className="flex flex-wrap gap-2">
        <Button type="button" disabled={!canStart} onClick={begin}>{t('pages.setup.import.review.start')}</Button>
        <Button type="button" variant="secondary" disabled={discard.pending} onClick={() => { void discard.confirmDiscard(); }}>
          {t('pages.setup.import.review.discard')}
        </Button>
      </div>
      {discard.dialog}
    </div>
  );
}
