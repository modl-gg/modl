import { FileText, Image, Video, File } from 'lucide-react';
import { useTranslation } from 'react-i18next';
import { Chip, ChipRemoveButton } from '@/components/ui/Chip';
import { truncateFileName } from '@/features/ticket/messages/file-names';
import { toast } from '@/components/ui/use-toast';
import type { UploadedTicketAttachment } from '@/features/ticket/messages/ticket-attachments';
import MediaUpload from '@/features/media/MediaUpload';

const MAX_CHIP_FILE_NAME_LENGTH = 20;

interface TicketAttachmentsProps {
  ticketId: string;
  ticketType?: string;
  attachments: readonly UploadedTicketAttachment[];
  onAdd: (attachment: UploadedTicketAttachment) => void;
  onRemove: (attachment: UploadedTicketAttachment) => void;
  onUploadingChange: (uploading: boolean) => void;
}

function FileIcon({ type }: { type: string }) {
  if (type.startsWith('image/')) return <Image className="h-4 w-4" />;
  if (type.startsWith('video/')) return <Video className="h-4 w-4" />;
  if (type === 'application/pdf') return <FileText className="h-4 w-4" />;
  return <File className="h-4 w-4" />;
}

export function TicketAttachments({ ticketId, ticketType = 'general', attachments, onAdd, onRemove, onUploadingChange }: TicketAttachmentsProps) {
  const { t } = useTranslation();

  const handleUploadComplete = (result: { url: string; key: string }, file?: File) => {
    onAdd({
      id: result.key,
      url: result.url,
      key: result.key,
      fileName: file?.name || result.url.split('/').pop() || result.key,
      fileType: file?.type || 'application/octet-stream',
      fileSize: file?.size ?? 0,
      uploadedAt: new Date().toISOString(),
    });
  };

  const remove = (attachment: UploadedTicketAttachment) => {
    onRemove(attachment);
    toast({
      title: t('upload.attachmentRemoved'),
      description: t('upload.attachmentRemovedDesc', { name: attachment.fileName }),
    });
  };

  return (
    <div className="flex items-center gap-2">
      <MediaUpload
        uploadType="ticket"
        attachedCount={attachments.length}
        onUploadComplete={handleUploadComplete}
        onUploadingChange={onUploadingChange}
        metadata={{ ticketId, ticketType }}
        variant="button-only"
        maxFiles={10}
      />
      {attachments.length > 0 && (
        <div className="flex items-center gap-2 flex-wrap">
          {attachments.map((attachment) => (
            <Chip key={attachment.id}>
              <FileIcon type={attachment.fileType} />
              <span>{truncateFileName(attachment.fileName, MAX_CHIP_FILE_NAME_LENGTH)}</span>
              <ChipRemoveButton
                label={t('upload.removeNamed', { name: attachment.fileName })}
                onClick={() => { remove(attachment); }}
              />
            </Chip>
          ))}
        </div>
      )}
    </div>
  );
}

export default TicketAttachments;
