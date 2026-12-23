import { homePath } from '@/lib/home-path';
import { useHomepageEnabled } from '@/hooks/use-public-settings';

export function useHomePath(): string {
  return homePath(useHomepageEnabled());
}
