import { LoadingSpinner } from '@/components/ui/loading-spinner';

export function PageLoader() {
  return (
    <div className="flex min-h-[200px] items-center justify-center">
      <LoadingSpinner className="h-6 w-6 text-primary" />
    </div>
  );
}
