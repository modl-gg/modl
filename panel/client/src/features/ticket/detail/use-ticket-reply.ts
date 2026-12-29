import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { apiErrorCode } from '@/api/http-error';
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
import { useUpdateTicket, type PanelTicket } from '@/features/ticket/tickets';
import type { TicketAttachmentInput } from '@/features/ticket/messages/ticket-attachments';
import type { TicketReplyInput } from '@/features/ticket/ticket-wire';
import { appealModificationOf, type AppealModification } from './appeal-decision';
import { appealDecisionOf, closesTicket, quickActionOf, replyActionLabel, type ReplyChoice, type ResolvedChoice } from '../messages/quick-actions';
import type { ReduceDuration } from './ReduceDurationFields';

const LARGE_UPLOAD_BYTES = 5 * 1024 * 1024;
const BYTES_PER_MEGABYTE = 1024 * 1024;

function asSentence(text: string): string {
  return /[.!?。।]$/u.test(text) ? text : `${text}.`;
}

class AttachmentUploadError extends Error {}

export interface ReplyDraft {
  readonly text: string;
  readonly template: string;
  readonly choice: ReplyChoice;
  readonly reduceDuration: ReduceDuration;
  readonly files: readonly File[];
}

export const INITIAL_REPLY_DRAFT: ReplyDraft = {
  text: '',
  template: '',
  choice: { kind: 'comment' },
  reduceDuration: { value: 0, unit: 'days' },
  files: [],
};

export type PunishmentWithReply = (reply: TicketReplyInput | undefined) => Promise<void>;

export interface TicketReply {
  draft: ReplyDraft;
  updateDraft: (update: (draft: ReplyDraft) => ReplyDraft) => void;
  submit: (choice: ResolvedChoice) => void;
  sendWithPunishment: (choice: ResolvedChoice, apply: PunishmentWithReply) => Promise<void>;
  isSubmitting: boolean;
  sentCount: number;
}

export function useTicketReply(ticket: PanelTicket): TicketReply {
  const { t } = useTranslation();
  const { user } = useAuth();
  const rememberedUploads = useRememberedUploads<Awaited<ReturnType<typeof uploadMedia>>>();
  const updateTicket = useUpdateTicket();
  const modifyPunishment = useModifyPunishment();
  const [draft, setDraft] = useState<ReplyDraft>(INITIAL_REPLY_DRAFT);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [sentCount, setSentCount] = useState(0);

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

  const send = async (sent: ReplyDraft, choice: ResolvedChoice, modification: AppealModification | undefined): Promise<boolean> => {
    const newReply: TicketReplyInput = {
      content: sent.text.trim(),
      action: replyActionLabel(choice),
      attachments: await uploadFiles(sent.files, t('ticket.uploadFailedDesc')),
    };
    if (modification !== undefined) {
      return decideAppeal(modification, newReply);
    }

    await updateTicket.mutateAsync({
      id: ticket.id,
      author: user?.username ?? '',
      data: {
        ...(closesTicket(choice) ? { locked: true, status: 'Closed' } : {}),
        newReply,
      },
    });
    return true;
  };

  const markSent = (sent: ReplyDraft) => {
    rememberedUploads.forget(sent.files);
    setDraft((current) => (current === sent ? INITIAL_REPLY_DRAFT : current));
    setSentCount((count) => count + 1);
  };

  const reportFailure = (error: unknown) => {
    toastFailure(error, error instanceof AttachmentUploadError
      ? { title: t('upload.uploadFailed'), description: error.message }
      : { title: t('toast.error'), description: refusalText(error, t, t('ticket.replyFailed')) });
  };

  const submit = (choice: ResolvedChoice) => {
    if (isSubmitting) return;
    const sent = draft;
    const decision = appealDecisionOf(quickActionOf(choice));
    const appealModification = decision === undefined
      ? undefined
      : appealModificationOf(decision, sent.reduceDuration, ticket);
    if (appealModification?.ok === false) {
      toast({ title: t('toast.error'), description: t(appealModification.issueKey), variant: 'destructive' });
      return;
    }

    setIsSubmitting(true);
    send(sent, choice, appealModification?.modification)
      .then((delivered) => {
        if (delivered) markSent(sent);
      })
      .catch(reportFailure)
      .finally(() => {
        setIsSubmitting(false);
      });
  };

  const sendWithPunishment = async (choice: ResolvedChoice, apply: PunishmentWithReply): Promise<void> => {
    const sent = draft;
    const content = sent.text.trim();
    if (content === '') {
      if (sent.files.length > 0) throw new Error(t('ticket.punishment.attachmentsNeedReply'));
      await apply(undefined);
      return;
    }
    setIsSubmitting(true);
    try {
      const attachments = await uploadFiles(sent.files, t('ticket.punishment.attachmentsNotUploaded'));
      await apply({ content, action: replyActionLabel(choice), attachments });
      markSent(sent);
    } finally {
      setIsSubmitting(false);
    }
  };

  return { draft, updateDraft: setDraft, submit, sendWithPunishment, isSubmitting, sentCount };
}
