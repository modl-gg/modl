import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import MediaUpload from '@/features/media/MediaUpload';
import { Chip, ChipRemoveButton } from '@/components/ui/Chip';
import { Input } from '@/components/ui/Input';
import type { PunishmentEvidenceEntry, UploadedEvidenceFile } from '@/features/punishment/issue/punishment-request';

const UNKNOWN_FILE_TYPE = 'application/octet-stream';

interface EvidenceFieldProps {
  readonly entry: PunishmentEvidenceEntry;
  readonly label: string;
  readonly playerId: string | undefined;
  readonly onTextChange: (text: string) => void;
  readonly onFileChange: (file: UploadedEvidenceFile | null) => void;
  readonly onUploadingChange: (uploading: boolean) => void;
  readonly children?: ReactNode;
}

export function EvidenceField({ entry, label, playerId, onTextChange, onFileChange, onUploadingChange, children }: EvidenceFieldProps) {
  const { t } = useTranslation();
  const { text, file } = entry;

  return (
    <div className="space-y-1.5">
      <div className="flex items-center gap-2">
        <Input
          className="h-9 flex-1"
          aria-label={label}
          placeholder={t('punishment.evidencePlaceholder')}
          value={text}
          onChange={(event) => { onTextChange(event.target.value); }}
        />
        <MediaUpload
          uploadType="evidence"
          attachedCount={file === null ? 0 : 1}
          maxFiles={1}
          metadata={{ playerId, category: 'punishment' }}
          onUploadComplete={(result, uploaded) => {
            onFileChange({
              url: result.url,
              fileName: uploaded?.name || t('evidence.unknownFile'),
              fileType: uploaded?.type || UNKNOWN_FILE_TYPE,
              fileSize: uploaded?.size ?? 0,
            });
          }}
          onUploadingChange={onUploadingChange}
        />
        {children}
      </div>
      {file !== null && (
        <Chip>
          <span className="truncate">{file.fileName}</span>
          <ChipRemoveButton label={t('upload.removeNamed', { name: file.fileName })} onClick={() => { onFileChange(null); }} />
        </Chip>
      )}
    </div>
  );
}
