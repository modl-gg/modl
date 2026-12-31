import { useTranslation } from 'react-i18next';
import { safeExternalHref } from '@/lib/utils';
import { AttachmentTile } from '@/features/attachment/AttachmentTile';
import type { AttachmentFile, AttachmentTarget } from '@/features/attachment/attachment-target';
import { useAttachmentViewer } from '@/features/attachment/use-attachment-viewer';
import { formatDateWithTime } from '@/lib/time/date-utils';
import { keyByContent } from '@/lib/stable-keys';
import { useOpenReplay } from '@/features/replay/use-replay-dialog';
import { replayIdFromLink } from '@/features/replay/replay-reference';

export interface EvidenceEntry {
  text?: string | undefined;
  type?: string | undefined;
  url?: string | undefined;
  uploadedBy?: string | undefined;
  uploadedById?: string | undefined;
  uploadedAt?: string | undefined;
  issuerName?: string;
  date?: string;
  fileUrl?: string;
  fileName?: string | undefined;
  fileType?: string | undefined;
  fileSize?: number | undefined;
}

export type EvidenceValue = string | EvidenceEntry;

export interface EvidenceListProps {
  evidence?: EvidenceValue[];
  className?: string;
}

interface NormalizedEvidence {
  text: string;
  issuer: string | null;
  date: string | null;
  type: string;
  fileUrl: string;
  fileName: string;
}

function normalizeEvidence(item: EvidenceValue): NormalizedEvidence {
  if (typeof item === 'string') {
    return {
      text: item,
      issuer: null,
      date: null,
      type: (/^https?:\/\//.exec(item)) ? 'url' : 'text',
      fileUrl: '',
      fileName: '',
    };
  }

  const issuer = item.uploadedBy || item.issuerName || null;
  const dateValue = item.uploadedAt || item.date;
  const date = dateValue ? formatDateWithTime(dateValue) : null;
  const type = item.type || 'text';
  const fileUrl = item.url || item.fileUrl || '';
  const fileName = item.fileName || '';
  const text = item.text || (fileUrl && type === 'url' ? fileUrl : '');

  return {
    text,
    issuer,
    date,
    type,
    fileUrl,
    fileName,
  };
}

function ReplayEvidenceLink({ href, replayId, text }: { href: string; replayId: string; text: string }) {
  const openReplay = useOpenReplay();
  return (
    <a
      href={href}
      className="text-primary hover:underline break-all"
      onClick={(event) => {
        if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) return;
        event.preventDefault();
        openReplay(replayId);
      }}
    >
      {text}
    </a>
  );
}

function replayEvidenceOf({ type, text }: NormalizedEvidence): { readonly href: string; readonly replayId: string } | null {
  const href = type === 'url' ? safeExternalHref(text) : undefined;
  const replayId = href === undefined ? null : replayIdFromLink(href, window.location.origin);
  return href === undefined || replayId === null ? null : { href, replayId };
}

function attachmentOf({ type, text, fileUrl, fileName }: NormalizedEvidence): AttachmentFile {
  if (type === 'file') return { url: fileUrl, name: fileName };
  return { url: type === 'url' ? text : '', name: text };
}

interface EvidenceListItemProps {
  item: NormalizedEvidence;
  target: AttachmentTarget | undefined;
  onOpen: (target: AttachmentTarget) => void;
}

function EvidenceListItem({ item, target, onOpen }: EvidenceListItemProps) {
  const { t } = useTranslation();
  const { text, issuer, date, type, fileName } = item;
  const replay = replayEvidenceOf(item);
  const opens = replay === null && target !== undefined && target.action !== 'none';

  return (
    <li className="space-y-1 text-sm">
      {replay !== null && <ReplayEvidenceLink {...replay} text={text} />}
      {opens && <AttachmentTile target={target} onOpen={onOpen} />}
      {replay === null && text !== '' && text !== fileName && (type !== 'url' || !opens) && <div className="wrap-anywhere">{text}</div>}
      {!opens && type === 'file' && <div>{fileName || t('evidence.unknownFile')}</div>}
      <p className="text-xs text-muted-foreground">
        {t('evidence.issuedBy', { issuer: issuer ?? t('evidence.system'), date: date ?? t('common.unknown') })}
      </p>
    </li>
  );
}

function evidenceContentKey(item: EvidenceValue): string {
  if (typeof item === 'string') {
    return item;
  }
  return [item.url, item.fileUrl, item.text, item.uploadedAt, item.date].map((part) => part ?? '').join('|');
}

export function EvidenceList({ evidence, className }: EvidenceListProps) {
  const { t } = useTranslation();
  const items = keyByContent(evidence ?? [], evidenceContentKey).map(({ key, item }) => ({ key, item: normalizeEvidence(item) }));
  const { targets, open, dialog } = useAttachmentViewer(items.map(({ item }) => attachmentOf(item)));

  return (
    <div className={className}>
      <p className="mb-1 text-xs font-medium text-muted-foreground">{t('punishment.evidence')}</p>
      {items.length > 0 ? (
        <ul className="space-y-2">
          {items.map(({ key, item }, index) => (
            <EvidenceListItem key={key} item={item} target={targets[index]} onOpen={open} />
          ))}
        </ul>
      ) : (
        <p className="text-sm text-muted-foreground">{t('player.noEvidence')}</p>
      )}
      {dialog}
    </div>
  );
}
