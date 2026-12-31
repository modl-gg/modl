import { useTranslation } from 'react-i18next';
import { TicketFileIcon } from '@/features/ticket/messages/TicketFileIcon';

export interface ChosenFile {
  readonly id: string;
  readonly fileType: string;
  readonly label: string;
}

interface ChosenFilesProps {
  readonly files: readonly ChosenFile[];
  readonly onRemove: (id: string) => void;
}

export function ChosenFiles({ files, onRemove }: ChosenFilesProps) {
  const { t } = useTranslation();
  return files.map((file) => (
    <div key={file.id} className="flex items-center justify-between p-2 bg-muted/50 rounded border">
      <div className="flex items-center gap-2">
        <TicketFileIcon fileType={file.fileType} />
        <span className="text-sm">{file.label}</span>
      </div>
      <button
        type="button"
        onClick={() => { onRemove(file.id); }}
        className="text-destructive-text hover:text-destructive-text/80 text-sm"
      >
        {t('appeals.remove')}
      </button>
    </div>
  ));
}
