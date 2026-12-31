import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Play } from 'lucide-react';
import { ChipButton } from '@/components/ui/Chip';
import { cn } from '@/lib/utils';
import { AttachmentIcon } from './AttachmentIcon';
import { storedDownloadUrl, targetName, type AttachmentTarget, type PreviewableFile } from './attachment-target';
import { useFileGone } from './file-presence';
import { isDrawableImage } from './viewer/image-view';

const PICTURE_CLASS = 'block max-h-[300px] max-w-full rounded-md bg-black object-contain';

interface PictureProps {
  readonly file: PreviewableFile;
  readonly onOpen: () => void;
  readonly onUnusable: () => void;
}

function PictureButton({ file, onOpen, children }: Omit<PictureProps, 'onUnusable'> & { readonly children: ReactNode }) {
  const { t } = useTranslation();
  return (
    <button
      type="button"
      aria-label={t('ticket.filePreviewOpen', { name: file.name })}
      className="relative block w-fit max-w-sm rounded-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      onClick={onOpen}
    >
      {children}
    </button>
  );
}

function ImageTile({ file, onOpen, onUnusable }: PictureProps) {
  const [checked, setChecked] = useState(false);
  return (
    <PictureButton file={file} onOpen={onOpen}>
      <img
        src={file.url}
        alt=""
        loading="lazy"
        className={cn(PICTURE_CLASS, !checked && 'invisible')}
        onLoad={({ currentTarget }) => {
          if (isDrawableImage({ width: currentTarget.naturalWidth, height: currentTarget.naturalHeight })) setChecked(true);
          else onUnusable();
        }}
        onError={onUnusable}
      />
    </PictureButton>
  );
}

function VideoTile({ file, onOpen, onUnusable }: PictureProps) {
  return (
    <PictureButton file={file} onOpen={onOpen}>
      <video src={`${file.url}#t=0.1`} muted playsInline preload="metadata" tabIndex={-1} aria-hidden="true" className={PICTURE_CLASS} onError={onUnusable} />
      <Play className="pointer-events-none absolute inset-0 m-auto h-10 w-10 fill-white text-white drop-shadow-md" aria-hidden="true" />
    </PictureButton>
  );
}

interface AttachmentTileProps {
  readonly target: AttachmentTarget;
  readonly onOpen: (target: AttachmentTarget) => void;
}

function pictureOf(target: AttachmentTarget): PreviewableFile | null {
  return target.action === 'preview' && (target.file.kind === 'image' || target.file.kind === 'video') ? target.file : null;
}

export function AttachmentTile({ target, onOpen }: AttachmentTileProps) {
  const { t } = useTranslation();
  const [unusable, setUnusable] = useState(false);
  const picture = unusable ? null : pictureOf(target);
  const gone = useFileGone(picture === null ? storedDownloadUrl(target) : null).data === true;
  const open = () => { onOpen(target); };
  const pictureProps = { onOpen: open, onUnusable: () => { setUnusable(true); } };

  if (picture !== null) {
    return picture.kind === 'image' ? <ImageTile file={picture} {...pictureProps} /> : <VideoTile file={picture} {...pictureProps} />;
  }
  return (
    <>
      <ChipButton className="w-fit" disabled={gone || target.action === 'none'} onClick={open}>
        <AttachmentIcon target={target} />
        <span className="truncate">{targetName(target) || t('ticket.defaultFileName')}</span>
      </ChipButton>
      {gone && <span className="block text-xs text-muted-foreground">{t('attachment.missing')}</span>}
    </>
  );
}
