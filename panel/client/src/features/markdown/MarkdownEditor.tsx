import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import MediaUpload from '@/features/media/MediaUpload';
import MarkdownHelp from '@/features/markdown/MarkdownHelp';
import type { MediaUploadType } from '@/features/media/use-media-upload';
import { blockInsertion, mediaMarkdown } from '@/features/markdown/markdown-media';

interface MarkdownEditorProps {
  value: string;
  onChange: (value: string) => void;
  onUploadingChange: (uploading: boolean) => void;
  uploadType: MediaUploadType;
  maxLength?: number;
}

const MarkdownEditor = ({
  value,
  onChange,
  onUploadingChange,
  uploadType,
  maxLength,
}: MarkdownEditorProps) => {
  const { t } = useTranslation();
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const caretPlacedRef = useRef(false);

  const insertMedia = (result: { url: string; key: string }, file?: File) => {
    const textarea = textareaRef.current;
    if (textarea === null) return;
    const block = mediaMarkdown({ name: file?.name ?? result.key, url: result.url, contentType: file?.type ?? '' });
    const current = textarea.value;
    const start = caretPlacedRef.current ? textarea.selectionStart : current.length;
    const end = caretPlacedRef.current ? textarea.selectionEnd : current.length;
    textarea.setRangeText(blockInsertion(current.slice(0, start), current.slice(end), block), start, end, 'end');
    caretPlacedRef.current = true;
    onChange(textarea.value);
  };

  return (
    <div className="rounded-md bg-field focus-within:ring-2 focus-within:ring-ring">
      <textarea
        ref={textareaRef}
        value={value}
        onChange={(e) => { onChange(e.target.value); }}
        onSelect={() => { caretPlacedRef.current = true; }}
        placeholder={t('markdown.enterContent')}
        rows={20}
        maxLength={maxLength}
        className="block min-h-40 w-full resize-y bg-transparent px-3 py-2 text-base focus:outline-hidden md:text-sm"
        aria-label={t('markdown.editorLabel')}
      />
      <div className="flex flex-wrap items-center gap-2 p-1.5">
        <MediaUpload uploadType={uploadType} attachedCount={0} onUploadComplete={insertMedia} onUploadingChange={onUploadingChange} />
        <MarkdownHelp />
      </div>
    </div>
  );
};

export default MarkdownEditor;
