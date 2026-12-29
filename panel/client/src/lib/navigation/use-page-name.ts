import { useEffect } from 'react';
import { setPageName } from '@/lib/navigation/page-name';

export function usePageName(name: string | null): void {
  useEffect(() => {
    setPageName(name);
    return () => {
      setPageName(null);
    };
  }, [name]);
}
