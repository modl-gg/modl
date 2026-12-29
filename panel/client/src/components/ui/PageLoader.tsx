import { LoadingSpinner } from '@/components/ui/LoadingSpinner';

export function PageLoader() {
  return (
    <div className="flex min-h-[200px] items-center justify-center">
      <LoadingSpinner className="h-6 w-6 text-primary" />
    </div>
  );
}
