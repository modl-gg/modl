import { useQuery } from '@tanstack/react-query';

const GONE_STATUS = 404;

export async function isFileGone(downloadUrl: string, signal?: AbortSignal): Promise<boolean> {
  try {
    const response = await fetch(downloadUrl, { method: 'HEAD', redirect: 'manual', signal: signal ?? null });
    return response.status === GONE_STATUS;
  } catch {
    return false;
  }
}

export function useFileGone(downloadUrl: string | null) {
  return useQuery({
    queryKey: ['attachment-gone', downloadUrl],
    queryFn: async ({ signal }) => downloadUrl !== null && isFileGone(downloadUrl, signal),
    enabled: downloadUrl !== null,
    staleTime: Number.POSITIVE_INFINITY,
    retry: false,
  });
}
