import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { formatFileSize } from '@/lib/file-utils';
import { readAttachmentStart } from '../attachment-bytes';
import type { PreviewableFile } from '../attachment-target';
import { decodePlainText } from './plain-text';
import { PreviewFailure } from './PreviewFailure';
import { StageSpinner } from './StageSpinner';
import { focusStage, ViewerStage, type StageContext } from './ViewerStage';

const SHOWN_BYTES = 512 * 1024;

export function TextPreview({ file, failure, ...stage }: { readonly file: PreviewableFile } & StageContext) {
  const { t } = useTranslation();
  const { data, isPending } = useQuery({
    queryKey: ['attachment-text', file.url],
    queryFn: async ({ signal }) => {
      const { bytes, truncated } = await readAttachmentStart(file.url, SHOWN_BYTES, signal);
      return { text: decodePlainText(bytes), truncated };
    },
    staleTime: Number.POSITIVE_INFINITY,
    gcTime: 0,
    retry: false,
  });
  const text = data?.text ?? null;

  return (
    <ViewerStage {...stage} arrowsStepFiles>
      {isPending && <StageSpinner />}
      {!isPending && text === null && <PreviewFailure {...failure} problem="unreadable" />}
      {text !== null && (
        <div ref={focusStage} tabIndex={0} role="region" aria-label={file.name} className="h-full overflow-y-auto p-4 outline-none">
          <pre className="whitespace-pre-wrap font-mono text-xs leading-relaxed [overflow-wrap:anywhere]">{text}</pre>
          {data?.truncated === true && (
            <p className="pt-4 text-xs text-muted-foreground">{t('attachment.truncated', { size: formatFileSize(SHOWN_BYTES) })}</p>
          )}
        </div>
      )}
    </ViewerStage>
  );
}
