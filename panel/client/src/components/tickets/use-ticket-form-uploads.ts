import { useTranslation } from 'react-i18next';
import { uploadMedia } from '@/hooks/use-media-upload';
import { useRememberedUploads } from '@/hooks/use-remembered-uploads';
import { refusalText } from '@/lib/refusal-messages';
import type { TicketFormUploader, TicketPendingFiles } from '@/lib/ticket-form';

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
