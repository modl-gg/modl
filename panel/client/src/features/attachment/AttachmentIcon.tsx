import { File, FileAudio, FileText, Image, Link2, Video, type LucideIcon } from 'lucide-react';
import type { AttachmentTarget, PreviewKind } from './attachment-target';

const ICONS: Readonly<Record<PreviewKind | 'file' | 'link', LucideIcon>> = {
  image: Image,
  video: Video,
  audio: FileAudio,
  pdf: FileText,
  text: FileText,
  file: File,
  link: Link2,
};

function iconNameOf(target: AttachmentTarget): keyof typeof ICONS {
  switch (target.action) {
    case 'preview':
      return target.file.kind;
    case 'leave':
    case 'visit':
      return 'link';
    case 'download':
    case 'none':
      return 'file';
  }
}

export function AttachmentIcon({ target }: { readonly target: AttachmentTarget }) {
  const Icon = ICONS[iconNameOf(target)];
  return <Icon className="h-3 w-3 shrink-0" aria-hidden="true" />;
}
