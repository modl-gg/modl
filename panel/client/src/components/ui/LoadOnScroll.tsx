import { useEffect, useEffectEvent, useRef } from 'react';
import { LoadFailure } from './LoadFailure';
import { LoadingSpinner } from './LoadingSpinner';

interface LoadOnScrollProps {
  readonly loading: boolean;
  readonly failure: string | null;
  readonly eager?: boolean;
  readonly onLoad: () => void;
}

export function LoadOnScroll({ loading, failure, eager = false, onLoad }: LoadOnScrollProps) {
  const markerRef = useRef<HTMLDivElement>(null);
  const load = useEffectEvent(onLoad);
  const waiting = !loading && failure === null;

  useEffect(() => {
    if (!waiting || markerRef.current === null) return undefined;
    if (eager) {
      load();
      return undefined;
    }
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((entry) => entry.isIntersecting)) load();
    });
    observer.observe(markerRef.current);
    return () => { observer.disconnect(); };
  }, [waiting, eager]);

  return (
    <div ref={markerRef} className="flex min-h-8 items-center justify-center">
      {failure === null
        ? loading && <LoadingSpinner className="h-5 w-5 text-muted-foreground" />
        : <LoadFailure className="py-2" message={failure} retrying={loading} onRetry={onLoad} />}
    </div>
  );
}
