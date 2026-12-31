import { LoadingSpinner } from '@/components/ui/LoadingSpinner';

export function StageSpinner() {
  return <LoadingSpinner className="pointer-events-none absolute inset-0 m-auto h-6 w-6 text-muted-foreground" />;
}
