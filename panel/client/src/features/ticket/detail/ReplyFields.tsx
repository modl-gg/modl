import { useId, useRef, type KeyboardEvent, type Ref } from 'react';
import { useTranslation } from 'react-i18next';
import { Chip, ChipRemoveButton } from '@/components/ui/Chip';
import { Label } from '@/components/ui/Label';
import { Textarea } from '@/components/ui/Textarea';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';
import MediaUpload from '@/features/media/MediaUpload';
import { keyByContent } from '@/lib/stable-keys';
import { truncateFileName } from '../messages/file-names';
import { PendingFilePreview } from './PendingFilePreview';
import type { TicketReply } from './use-ticket-reply';

const COMPOSED_JUST_NOW_MS = 50;
const TOUCH_KEYBOARD = '(pointer: coarse)';

function pendingFileKey(file: File): string {
  return `${file.name}|${String(file.size)}|${String(file.lastModified)}`;
}

function isSendKey(event: KeyboardEvent): boolean {
  return event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing && !window.matchMedia(TOUCH_KEYBOARD).matches;
}

interface ReplyTextProps {
  reply: TicketReply;
  id?: string;
  placeholder?: string;
  disabled?: boolean;
  onSend?: () => void;
  textRef?: Ref<HTMLTextAreaElement>;
}

export function ReplyText({ reply: { draft, updateDraft }, id, placeholder, disabled = false, onSend, textRef }: ReplyTextProps) {
  const { t } = useTranslation();
  const composedAtRef = useRef(-COMPOSED_JUST_NOW_MS);
  return (
    <>
      <Textarea
        ref={textRef}
        id={id}
        className="field-sizing-content max-h-[40dvh] min-h-9 supports-[field-sizing:content]:resize-none"
        aria-label={t('ticket.replyLabel')}
        placeholder={placeholder}
        disabled={disabled}
        maxLength={MESSAGE_MAX_LENGTH}
        value={draft.text}
        onChange={(event) => {
          const text = event.target.value;
          updateDraft((previous) => ({ ...previous, text }));
        }}
        onCompositionEnd={(event) => { composedAtRef.current = event.timeStamp; }}
        onKeyDown={(event) => {
          const confirmsComposedText = event.timeStamp - composedAtRef.current < COMPOSED_JUST_NOW_MS;
          if (onSend === undefined || confirmsComposedText || !isSendKey(event)) return;
          event.preventDefault();
          onSend();
        }}
      />

      {draft.files.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {keyByContent(draft.files, pendingFileKey).map(({ key, item: file }) => (
            <Chip key={key}>
              <PendingFilePreview file={file} />
              <span>{truncateFileName(file.name)}</span>
              <span className="text-[10px]">{t('ticket.pendingFile')}</span>
              <ChipRemoveButton
                label={t('ticket.removeFile', { name: file.name })}
                onClick={() => {
                  updateDraft((previous) => ({ ...previous, files: previous.files.filter((candidate) => candidate !== file) }));
                }}
              />
            </Chip>
          ))}
        </div>
      )}
    </>
  );
}

interface ReplyAttachButtonProps {
  ticketId: string;
  reply: TicketReply;
  disabled?: boolean;
}

export function ReplyAttachButton({ ticketId, reply: { draft, updateDraft }, disabled = false }: ReplyAttachButtonProps) {
  return (
    <MediaUpload
      uploadType="ticket"
      attachedCount={draft.files.length}
      autoUpload={false}
      disabled={disabled}
      onFilesSelected={(files) => {
        updateDraft((previous) => ({ ...previous, files: [...previous.files, ...files] }));
      }}
      metadata={{ ticketId, fieldId: 'reply' }}
      variant="button-only"
      maxFiles={5}
    />
  );
}

export function LabeledReply({ ticketId, reply }: { ticketId: string; reply: TicketReply }) {
  const { t } = useTranslation();
  const textId = useId();
  return (
    <div className="space-y-2">
      <Label htmlFor={textId}>{t('ticket.replyLabel')}</Label>
      <ReplyText id={textId} reply={reply} />
      <ReplyAttachButton ticketId={ticketId} reply={reply} />
    </div>
  );
}
