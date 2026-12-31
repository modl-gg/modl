import { keyByContent } from '@/lib/stable-keys';
import type { AttachmentFile } from './attachment-target';
import { AttachmentTile } from './AttachmentTile';
import { useAttachmentViewer } from './use-attachment-viewer';

function targetKey(target: object): string {
  return JSON.stringify(target);
}

export function AttachmentList({ files }: { readonly files: readonly AttachmentFile[] }) {
  const viewer = useAttachmentViewer(files);
  if (files.length === 0) return null;
  return (
    <div className="mt-1 not-first:mt-2 flex flex-col items-start gap-2">
      {keyByContent(viewer.targets, targetKey).map(({ key, item }) => (
        <AttachmentTile key={key} target={item} onOpen={viewer.open} />
      ))}
      {viewer.dialog}
    </div>
  );
}
