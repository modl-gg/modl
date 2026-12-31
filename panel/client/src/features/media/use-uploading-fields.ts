import { useState } from 'react';
import { withUploading } from '@/features/media/upload-slots';

const NO_FIELDS: ReadonlySet<string> = new Set();

interface UploadingFields {
  readonly isUploading: boolean;
  readonly uploadingFields: ReadonlySet<string>;
  readonly markUploading: (field: string, uploading: boolean) => void;
}

export function useUploadingFields(): UploadingFields {
  const [fields, setFields] = useState(NO_FIELDS);

  return {
    isUploading: fields.size > 0,
    uploadingFields: fields,
    markUploading: (field, uploading) => { setFields((current) => withUploading(current, field, uploading)); },
  };
}
