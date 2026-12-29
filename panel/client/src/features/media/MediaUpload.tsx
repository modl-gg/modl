import { useState, useRef, useEffect, useEffectEvent, type ChangeEvent, type MouseEvent } from 'react';
import { Loader2 } from 'lucide-react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { LoadFailure } from '@/components/ui/LoadFailure';
import { toast } from '@/components/ui/use-toast';
import { cn } from '@/lib/utils';
import {
  mediaUploadRules,
  uploadMedia,
  useMediaUploadConfig,
  type MediaUploadRules,
  type MediaUploadType,
} from '@/features/media/use-media-upload';
import { formatFileSize } from '@/lib/file-utils';
import { toastFailure } from '@/api/failure-toast';
import { describeError } from '@/api/http-error';
import { refusalText } from '@/api/refusal-messages';
import { freeUploadSlots, withinSlots } from '@/features/media/upload-slots';

interface MediaPickerProps {
  uploadType: MediaUploadType;
  attachedCount: number;
  maxFiles?: number;
  metadata?: Record<string, unknown>;
  disabled?: boolean;
  className?: string;
  variant?: 'compact' | 'button-only';
}

interface ImmediateUploadProps extends MediaPickerProps {
  autoUpload?: true;
  onUploadComplete: (result: { url: string; key: string }, file?: File) => void;
  onUploadingChange: (uploading: boolean) => void;
  onFilesSelected?: never;
}

interface DeferredUploadProps extends MediaPickerProps {
  autoUpload: false;
  onFilesSelected: (files: File[]) => void;
  onUploadComplete?: never;
  onUploadingChange?: never;
}

type MediaUploadProps = ImmediateUploadProps | DeferredUploadProps;

export function MediaUpload({
  uploadType,
  attachedCount,
  onUploadComplete,
  maxFiles = 5,
  metadata = {},
  disabled = false,
  className,
  variant = 'button-only',
  autoUpload = true,
  onFilesSelected,
  onUploadingChange
}: MediaUploadProps) {
  const { t } = useTranslation();
  const [inFlight, setInFlight] = useState(0);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const isMountedRef = useRef(true);
  const mediaConfigQuery = useMediaUploadConfig();
  const mediaConfig = mediaConfigQuery.data;

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  const rules = mediaConfig === undefined ? undefined : mediaUploadRules(mediaConfig, uploadType);
  const isUploading = inFlight > 0;
  const reportUploading = useEffectEvent((uploading: boolean) => { onUploadingChange?.(uploading); });

  useEffect(() => {
    if (!isUploading) return undefined;
    reportUploading(true);
    return () => { reportUploading(false); };
  }, [isUploading]);

  const freeSlots = freeUploadSlots(maxFiles, attachedCount, inFlight);
  const unavailable = disabled || rules === undefined || isUploading || freeSlots === 0;

  const rejectionOf = (file: File, { allowedTypes, sizeLimit }: MediaUploadRules): string | null => {
    if (!allowedTypes.includes(file.type)) {
      return t('upload.unsupportedType', { type: file.type, allowed: allowedTypes.join(', ') });
    }
    if (file.size > sizeLimit) {
      return t('upload.fileTooLarge', { limit: formatFileSize(sizeLimit) });
    }
    return null;
  };

  const acceptableFiles = (files: FileList, uploadRules: MediaUploadRules): readonly File[] => {
    const valid: File[] = [];
    for (const file of Array.from(files)) {
      const rejection = rejectionOf(file, uploadRules);
      if (rejection === null) {
        valid.push(file);
        continue;
      }
      toast({
        title: t('upload.invalidFile'),
        description: t('upload.namedError', { name: file.name, error: rejection }),
        variant: 'destructive',
      });
    }
    const { accepted, dropped } = withinSlots(valid, freeSlots);
    if (dropped > 0) {
      toast({
        title: t('upload.maxFilesReached'),
        description: t('upload.maxFilesReachedDesc', { count: maxFiles }),
        variant: 'destructive',
      });
    }
    return accepted;
  };

  const uploadAll = async (files: readonly File[]) => {
    setInFlight(files.length);
    for (const file of files) {
      try {
        const result = await uploadMedia(file, uploadType, metadata);
        if (!isMountedRef.current) return;
        onUploadComplete?.(result, file);
      } catch (error) {
        if (!isMountedRef.current) return;
        toastFailure(error, {
          title: t('upload.uploadFailed'),
          description: t('upload.namedError', { name: file.name, error: refusalText(error, t, t('upload.uploadFailed')) }),
        });
      }
      setInFlight((count) => count - 1);
    }
  };

  const handleFileSelect = (files: FileList | null) => {
    if (files === null || files.length === 0 || rules === undefined || isUploading) return;
    const accepted = acceptableFiles(files, rules);
    if (accepted.length === 0) return;
    if (!autoUpload) {
      onFilesSelected?.([...accepted]);
      return;
    }
    void uploadAll(accepted);
  };

  const handleFileInputChange = (event: ChangeEvent<HTMLInputElement>) => {
    handleFileSelect(event.target.files);
    event.target.value = '';
  };

  const openFileDialog = (event: MouseEvent<HTMLButtonElement>) => {
    event.preventDefault();
    event.stopPropagation();
    if (!unavailable) {
      fileInputRef.current?.click();
    }
  };

  if (mediaConfigQuery.isLoadingError) {
    return (
      <LoadFailure
        className={cn('py-2', className)}
        message={describeError(mediaConfigQuery.error, t('common.unknownError'))}
        retrying={mediaConfigQuery.isFetching}
        onRetry={() => { void mediaConfigQuery.refetch(); }}
      />
    );
  }

  const fileInput = (
    <input
      ref={fileInputRef}
      type="file"
      multiple={maxFiles > 1}
      accept={rules?.allowedTypes.join(',')}
      onChange={handleFileInputChange}
      className="hidden"
      disabled={unavailable}
    />
  );

  if (variant === 'compact') {
    return (
      <div className={cn('w-full', className)}>
        {fileInput}
        <Button
          type="button"
          onClick={openFileDialog}
          disabled={unavailable}
          variant="secondary"
          className="w-full"
        >
          {isUploading && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
          {isUploading ? t('upload.uploading') : t('upload.uploadFiles')}
        </Button>
      </div>
    );
  }

  return (
    <>
      <Button
        type="button"
        onClick={openFileDialog}
        disabled={unavailable}
        className={className}
        size="sm"
        variant="secondary"
      >
        {isUploading && <Loader2 className="h-4 w-4 mr-1.5 animate-spin" />}
        {isUploading ? t('upload.uploading') : t('upload.attachFiles')}
      </Button>
      {fileInput}
    </>
  );
}

export default MediaUpload;