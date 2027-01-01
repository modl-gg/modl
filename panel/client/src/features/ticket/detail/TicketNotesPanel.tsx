import { useState, type Dispatch, type SetStateAction } from 'react';
import { useTranslation } from 'react-i18next';
import { Plus } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Chip, ChipRemoveButton } from '@/components/ui/Chip';
import { IconAction } from '@/components/ui/IconAction';
import { Section } from '@/components/ui/Section';
import { Textarea } from '@/components/ui/Textarea';
import MarkdownHelp from '@/features/markdown/MarkdownHelp';
import MarkdownRenderer from '@/features/markdown/MarkdownRenderer';
import { keyByContent } from '@/lib/stable-keys';
import { hasVisibleText } from '@/lib/visible-text';
import MediaUpload from '@/features/media/MediaUpload';
import { useAuth } from '@/app/session/use-auth';
import { toastFailure } from '@/api/failure-toast';
import { useIsAddingNote, useUpdateTicket, type PanelTicketNote } from '@/features/ticket/tickets';
import { formatDate } from '@/lib/time/date-utils';
import { TicketAttachmentList } from '../messages/TicketAttachmentList';
import { TicketFileIcon } from '../messages/TicketFileIcon';
import { NOTE_TEXT_MAX_LENGTH } from '@/features/ticket/ticket-limits';

const DEFAULT_FILE_TYPE = 'application/octet-stream';

interface NoteAttachment {
  key: string;
  url: string;
  fileName: string;
  fileType: string;
  fileSize: number;
}

export interface NoteDraft {
  readonly text: string;
  readonly attachments: readonly NoteAttachment[];
}

const EMPTY_NOTE_DRAFT: NoteDraft = { text: '', attachments: [] };

function noteTextOf(text: string, attachments: readonly NoteAttachment[]): string {
  return hasVisibleText(text) ? text.trim() : attachments.map((attachment) => attachment.fileName).join(', ').slice(0, NOTE_TEXT_MAX_LENGTH);
}

function NoteItem({ note }: { note: PanelTicketNote }) {
  const { t } = useTranslation();
  return (
    <li className="space-y-1 text-sm">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3">
        <span className="font-medium">{note.issuerName || t('playerTicket.staffBadge')}</span>
        {note.date > 0 && (
          <span className="text-xs text-muted-foreground shrink-0">{formatDate(new Date(note.date).toISOString())}</span>
        )}
      </div>
      <MarkdownRenderer content={note.text} className="text-sm leading-relaxed" />
      <TicketAttachmentList attachments={note.attachments} />
    </li>
  );
}

interface NoteComposerProps {
  ticketId: string;
  draft: NoteDraft;
  onChange: (update: (previous: NoteDraft) => NoteDraft) => void;
  onClose: () => void;
  onAdded: (added: NoteDraft) => void;
}

function NoteComposer({ ticketId, draft, onChange, onClose, onAdded }: NoteComposerProps) {
  const { t } = useTranslation();
  const { user } = useAuth();
  const updateTicket = useUpdateTicket();
  const isAdding = useIsAddingNote(ticketId);
  const { text, attachments } = draft;
  const [isUploading, setIsUploading] = useState(false);
  const body = noteTextOf(text, attachments);
  const canAdd = body !== '' && body.length <= NOTE_TEXT_MAX_LENGTH && !isUploading && !isAdding;

  const addNote = () => {
    if (!canAdd) return;
    updateTicket.mutateAsync({
      id: ticketId,
      data: {
        newNote: {
          text: body,
          attachments: attachments.map(({ url, fileName, fileType, fileSize }) => ({ url, fileName, fileType, fileSize })),
        },
      },
      author: user?.username ?? '',
    }).then(() => { onAdded(draft); }, (error: unknown) => {
      toastFailure(error, { title: t('toast.error'), description: t('ticket.notes.addFailed') });
    });
  };

  return (
    <div className="space-y-2">
      <Textarea
        autoFocus
        className="field-sizing-content max-h-[40dvh] min-h-20 supports-[field-sizing:content]:resize-none"
        placeholder={t('ticket.notes.placeholder')}
        maxLength={NOTE_TEXT_MAX_LENGTH}
        value={text}
        onChange={(event) => {
          const written = event.target.value;
          onChange((previous) => ({ ...previous, text: written }));
        }}
      />

      {attachments.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {attachments.map((attachment) => (
            <Chip key={attachment.key}>
              <TicketFileIcon fileType={attachment.fileType} />
              <span className="truncate">{attachment.fileName}</span>
              <ChipRemoveButton
                label={t('upload.removeAttachment')}
                onClick={() => {
                  onChange((previous) => ({ ...previous, attachments: previous.attachments.filter((candidate) => candidate.key !== attachment.key) }));
                }}
              />
            </Chip>
          ))}
        </div>
      )}

      <div className="flex flex-wrap items-center gap-2">
        <MediaUpload
          uploadType="ticket"
          attachedCount={attachments.length}
          onUploadingChange={setIsUploading}
          onUploadComplete={(result, file) => {
            const uploaded = {
              key: result.key || result.url,
              url: result.url,
              fileName: file?.name ?? t('evidence.unknownFile'),
              fileType: file?.type || DEFAULT_FILE_TYPE,
              fileSize: file?.size ?? 0,
            };
            onChange((previous) => ({ ...previous, attachments: [...previous.attachments, uploaded] }));
          }}
          metadata={{ ticketId, category: 'note' }}
          variant="button-only"
          maxFiles={5}
        />
        <MarkdownHelp />
        <div className="ml-auto flex gap-2">
          <Button variant="ghost" size="sm" onClick={onClose}>
            {t('common.cancel')}
          </Button>
          <Button size="sm" onClick={addNote} disabled={!canAdd}>
            {t('player.addNote')}
          </Button>
        </div>
      </div>
    </div>
  );
}

function noteContentKey(note: PanelTicketNote): string {
  return `${String(note.date)}|${note.issuerName}|${note.text}`;
}

interface TicketNotesPanelProps {
  ticketId: string;
  notes: readonly PanelTicketNote[];
  canView: boolean;
  canAdd: boolean;
  draft: NoteDraft | null;
  onDraftChange: Dispatch<SetStateAction<NoteDraft | null>>;
}

export function TicketNotesPanel({ ticketId, notes, canView, canAdd, draft, onDraftChange }: TicketNotesPanelProps) {
  const { t } = useTranslation();

  return (
    <Section
      title={t('ticket.tabs.notes')}
      className="space-y-3"
      action={canAdd && draft === null && (
        <IconAction variant="secondary" icon={Plus} label={t('ticket.notes.addStaffNote')} onClick={() => { onDraftChange(EMPTY_NOTE_DRAFT); }} />
      )}
    >
      {draft !== null && (
        <NoteComposer
          ticketId={ticketId}
          draft={draft}
          onChange={(update) => { onDraftChange((previous) => previous && update(previous)); }}
          onClose={() => { onDraftChange(null); }}
          onAdded={(added) => { onDraftChange((previous) => (previous === added ? null : previous)); }}
        />
      )}
      {canView && notes.length > 0 && (
        <ul className="space-y-4">
          {keyByContent(notes, noteContentKey).map(({ key, item }) => <NoteItem key={key} note={item} />)}
        </ul>
      )}
      {canView && notes.length === 0 && draft === null && <p className="text-label text-muted-foreground">{t('ticket.notes.empty')}</p>}
    </Section>
  );
}
