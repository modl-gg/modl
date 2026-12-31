import { Suspense, lazy, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Download } from 'lucide-react';
import { ErrorBoundary } from '@/components/ui/ErrorBoundary';
import { IconAction } from '@/components/ui/IconAction';
import { ViewerDialog, ViewerHeading } from '@/features/media/ViewerDialog';
import { saveUrl } from '@/lib/browser/save-blob';
import type { PreviewableFile } from '../attachment-target';
import { ImagePreview } from './ImagePreview';
import { MediaPreview, type SoundLevel } from './MediaPreview';
import { StageSpinner } from './StageSpinner';
import { TextPreview } from './TextPreview';
import { focusStage, type StageContext } from './ViewerStage';

const PdfPreview = lazy(async () => import('../pdf/PdfPreview'));

const START_SOUND: SoundLevel = { volume: 10, muted: false };

interface AttachmentDialogProps {
  readonly files: readonly PreviewableFile[];
  readonly file: PreviewableFile;
  readonly onShow: (file: PreviewableFile) => void;
  readonly onUnsafeDownload: (file: PreviewableFile) => void;
  readonly onClose: () => void;
}

export default function AttachmentDialog({ files, file, onShow, onUnsafeDownload, onClose }: AttachmentDialogProps) {
  const { t } = useTranslation();
  const contentRef = useRef<HTMLDivElement>(null);
  const frameRef = useRef<HTMLDivElement>(null);
  const [failedUrl, setFailedUrl] = useState<string | null>(null);
  const [sound, setSound] = useState(START_SOUND);
  const position = files.indexOf(file);

  const step = (direction: 1 | -1) => {
    const next = files[position + direction];
    if (next === undefined) return;
    onShow(next);
    focusStage(frameRef.current);
  };
  const askToDownload = () => {
    if (document.fullscreenElement instanceof Element) void document.exitFullscreen().catch(() => undefined);
    onUnsafeDownload(file);
  };
  const download = () => {
    if (failedUrl === file.url) askToDownload();
    else saveUrl(file.downloadUrl, file.name);
  };
  const stage: StageContext = {
    scope: contentRef,
    frame: frameRef,
    files: { position, count: files.length, step },
    failure: { downloadUrl: file.downloadUrl, onShown: () => { setFailedUrl(file.url); }, onDownload: askToDownload },
  };

  return (
    <ViewerDialog
      contentRef={contentRef}
      heading={<ViewerHeading title={file.name} details={[]} />}
      actions={<IconAction icon={Download} label={t('attachment.download')} onClick={download} />}
      onClose={onClose}
    >
      <div ref={frameRef} tabIndex={-1} className="relative h-full w-full outline-none">
        <ErrorBoundary resetKey={file.url}>
          <Suspense fallback={<StageSpinner />}>
            <Preview key={file.url} file={file} stage={stage} sound={sound} onSoundChange={setSound} />
          </Suspense>
        </ErrorBoundary>
      </div>
    </ViewerDialog>
  );
}

interface PreviewProps {
  readonly file: PreviewableFile;
  readonly stage: StageContext;
  readonly sound: SoundLevel;
  readonly onSoundChange: (sound: SoundLevel) => void;
}

function Preview({ file, stage, sound, onSoundChange }: PreviewProps) {
  switch (file.kind) {
    case 'image':
      return <ImagePreview file={file} {...stage} />;
    case 'video':
    case 'audio':
      return <MediaPreview file={file} sound={sound} onSoundChange={onSoundChange} {...stage} />;
    case 'pdf':
      return <PdfPreview file={file} {...stage} />;
    case 'text':
      return <TextPreview file={file} {...stage} />;
  }
}
