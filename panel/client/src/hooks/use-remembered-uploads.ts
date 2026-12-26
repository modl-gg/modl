import { useState } from 'react';
import { RememberedUploads } from '@/lib/remembered-uploads';

export function useRememberedUploads<Result>(): RememberedUploads<Result> {
  const [uploads] = useState(() => new RememberedUploads<Result>(Date.now));
  return uploads;
}
