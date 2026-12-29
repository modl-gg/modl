import { useTranslation } from 'react-i18next';
import { uploadMedia } from '@/features/media/use-media-upload';
import { useRememberedUploads } from '@/features/ticket/messages/use-remembered-uploads';
import { refusalText } from '@/api/refusal-messages';
import type { TicketFormUploader, TicketPendingFiles } from '@/features/ticket/public/ticket-form';

interface TicketFormTarget {
  readonly ticketId: string;
  readonly ticketType: string;
}

interface TicketFormUploads {
  readonly uploaderFor: (target: TicketFormTarget) => TicketFormUploader;
  readonly forget: (pendingFiles: TicketPendingFiles) => void;
}

export function useTicketFormUploads(): TicketFormUploads {
  const { t } = useTranslation();
  const uploads = useRememberedUploads<Awaited<ReturnType<typeof uploadMedia>>>();

  return {
    uploaderFor: (target) => async (file, field) => {
      try {
        return await uploads.upload(file, async () => uploadMedia(file, 'ticket', { ...target, fieldId: field.id }));
      } catch (error) {
        throw new Error(refusalText(error, t, t('upload.uploadFailed')), { cause: error });
      }
    },
    forget: (pendingFiles) => { uploads.forget(Object.values(pendingFiles).flat()); },
  };
}
