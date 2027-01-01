import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { apiErrorCode, ApiHttpError } from '@/api/http-error';
import { toastFailure } from '@/api/failure-toast';
import { refusalText } from '@/api/refusal-messages';
import {
  APPEAL_REDUCTION_NOT_SHORTER_CODE,
  APPROVAL_NEEDS_PARDON_CODE,
  SHORTENING_NEEDS_PARDON_CODE,
} from '@/features/punishment/punishment-actions';
import { useAuth } from '@/app/session/use-auth';
import { uploadMedia } from '@/features/media/use-media-upload';
import { useRememberedUploads } from '@/features/ticket/messages/use-remembered-uploads';
import { toast } from '@/components/ui/use-toast';
import { useModifyPunishment } from '@/features/punishment/punishments';
import { hasVisibleText } from '@/lib/visible-text';
import { randomId } from '@/lib/random-id';
import { useOutgoingReplies, useUpdateTicket, type PanelTicket } from '@/features/ticket/tickets';
import type { TicketAttachmentInput } from '@/features/ticket/messages/ticket-attachments';
import type { TicketReplyInput } from '@/features/ticket/ticket-wire';
import { appealModificationOf, type AppealModification } from './appeal-decision';
import { appealDecisionOf, closesTicket, quickActionOf, replyActionLabel, type ResolvedChoice } from '../messages/quick-actions';
import { afterFailure, afterSuccess, hasReply, INITIAL_REPLY_STATE, type ReplyDraft } from './reply-state';
import { useReplyState } from './use-reply-state';

const LARGE_UPLOAD_BYTES = 5 * 1024 * 1024;
const BYTES_PER_MEGABYTE = 1024 * 1024;

function asSentence(text: string): string {
  return /[.!?。।]$/u.test(text) ? text : `${text}.`;
}

class AttachmentUploadError extends Error {}

export type PunishmentWithReply = (reply: TicketReplyInput | undefined) => Promise<void>;

export interface TicketReply {
  draft: ReplyDraft;
  updateDraft: (update: (draft: ReplyDraft) => ReplyDraft) => void;
  submit: (choice: ResolvedChoice, textWhenEmpty?: string) => void;
  sendWithPunishment: (choice: ResolvedChoice, apply: PunishmentWithReply) => Promise<void>;
  isSubmitting: boolean;
}

export function useTicketReply(ticket: PanelTicket): TicketReply {
  const { t } = useTranslation();
  const { user } = useAuth();
  const rememberedUploads = useRememberedUploads<Awaited<ReturnType<typeof uploadMedia>>>();
  const updateTicket = useUpdateTicket();
  const modifyPunishment = useModifyPunishment();
  const [{ draft, unansweredId }, changeState] = useReplyState(ticket);
  const [isApplying, setIsApplying] = useState(false);
  const outgoing = useOutgoingReplies(ticket.id);
  const isSubmitting = isApplying || outgoing.length > 0;

  const updateDraft = (update: (draft: ReplyDraft) => ReplyDraft) => {
    changeState((state) => ({ ...state, draft: update(state.draft) }));
  };

  const pendingAttachment = (file: File): TicketAttachmentInput => ({
    id: '',
    url: '',
    key: '',
    fileName: file.name,
    fileType: file.type,
    fileSize: file.size,
    uploadedAt: '',
    uploadedBy: '',
  });

  const uploadFile = async (file: File) => rememberedUploads.upload(file, async () => {
    if (file.size > LARGE_UPLOAD_BYTES) {
      toast({
        title: t('upload.uploading'),
        description: t('ticket.uploadingFile', { name: file.name, size: Math.round(file.size / BYTES_PER_MEGABYTE) }),
      });
    }
    return uploadMedia(file, 'ticket', { ticketId: ticket.id, fieldId: 'reply' });
  });

  const uploadFiles = async (files: readonly File[], consequence: string): Promise<TicketAttachmentInput[]> => {
    const uploaded: TicketAttachmentInput[] = [];
    try {
      for (const file of files) {
        const result = await uploadFile(file);
        uploaded.push({
          id: result.key,
          url: result.url,
          key: result.key,
          fileName: file.name,
          fileType: file.type,
          fileSize: file.size,
          uploadedAt: new Date().toISOString(),
          uploadedBy: user?.username ?? '',
        });
      }
    } catch (error) {
      const reason = refusalText(error, t, t('upload.uploadFailed'));
      throw new AttachmentUploadError(`${asSentence(reason)} ${consequence}`, { cause: error });
    }
    return uploaded;
  };

  const appealRefusalMessage = (error: unknown): string => {
    const code = apiErrorCode(error);
    if (code === APPROVAL_NEEDS_PARDON_CODE) return t('ticket.appeal.approvalNeedsPardon');
    if (code === SHORTENING_NEEDS_PARDON_CODE) return t('ticket.appeal.reductionNeedsPardon');
    if (code === APPEAL_REDUCTION_NOT_SHORTER_CODE) return t('ticket.appeal.reductionNotShorter');
    return refusalText(error, t, t('ticket.appealActionFailed'));
  };

  const decideAppeal = async (modification: AppealModification, appealReply: TicketReplyInput): Promise<boolean> => {
    try {
      await modifyPunishment.mutateAsync({
        uuid: modification.playerUuid,
        punishmentId: modification.punishmentId,
        modificationType: modification.modificationType,
        newDurationMs: modification.newDurationMs,
        appealTicketId: ticket.id,
        appealReply,
      });
    } catch (error) {
      toastFailure(error, { title: t('toast.error'), description: appealRefusalMessage(error) });
      return false;
    }
    toast({
      title: t(modification.successTitleKey),
      description: t(modification.successDescriptionKey, { id: modification.punishmentId }),
    });
    return true;
  };

  const send = async (id: string, sent: ReplyDraft, content: string, choice: ResolvedChoice, modification: AppealModification | undefined): Promise<boolean> => {
    const newReply = { id, content, action: replyActionLabel(choice) };
    const uploadReplyFiles = async () => uploadFiles(sent.files, t('ticket.uploadFailedDesc'));
    if (modification !== undefined) {
      return decideAppeal(modification, { ...newReply, attachments: await uploadReplyFiles() });
    }

    await updateTicket.mutateAsync({
      id: ticket.id,
      author: user?.username ?? '',
      uploadReplyFiles,
      data: {
        ...(closesTicket(choice) ? { locked: true, status: 'Closed' } : {}),
        newReply: { ...newReply, attachments: sent.files.map(pendingAttachment) },
      },
    });
    return true;
  };

  const markSent = (sent: ReplyDraft) => {
    rememberedUploads.forget(sent.files);
    changeState((state) => afterSuccess(state, sent));
  };

  const reportFailure = (error: unknown) => {
    toastFailure(error, error instanceof AttachmentUploadError
      ? { title: t('upload.uploadFailed'), description: error.message }
      : { title: t('toast.error'), description: error instanceof ApiHttpError ? refusalText(error, t, t('ticket.replyFailed')) : t('ticket.replyFailed') });
  };

  const submit = (choice: ResolvedChoice, textWhenEmpty = '') => {
    if (isSubmitting) return;
    const sent = draft;
    const content = hasVisibleText(sent.text) ? sent.text.trim() : textWhenEmpty;
    const decision = appealDecisionOf(quickActionOf(choice));
    const appealModification = decision === undefined
      ? undefined
      : appealModificationOf(decision, sent.reduceDuration, ticket);
    if (appealModification?.ok === false) {
      toast({ title: t('toast.error'), description: t(appealModification.issueKey), variant: 'destructive' });
      return;
    }

    const id = unansweredId ?? randomId();
    setIsApplying(true);
    if (appealModification === undefined) changeState(() => INITIAL_REPLY_STATE);
    send(id, sent, content, choice, appealModification?.modification)
      .then((delivered) => {
        if (delivered) markSent(sent);
      })
      .catch((error: unknown) => {
        changeState((state) => afterFailure(state, sent, id));
        reportFailure(error);
      })
      .finally(() => {
        setIsApplying(false);
      });
  };

  const sendWithPunishment = async (choice: ResolvedChoice, apply: PunishmentWithReply): Promise<void> => {
    const sent = draft;
    if (!hasReply(sent)) {
      await apply(undefined);
      markSent(sent);
      return;
    }
    setIsApplying(true);
    try {
      const attachments = await uploadFiles(sent.files, t('ticket.punishment.attachmentsNotUploaded'));
      await apply({ content: sent.text.trim(), action: replyActionLabel(choice), attachments });
      markSent(sent);
    } finally {
      setIsApplying(false);
    }
  };

  return { draft, updateDraft, submit, sendWithPunishment, isSubmitting };
}
