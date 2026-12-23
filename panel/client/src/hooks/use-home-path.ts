import { homePath, publicPreview, type PublicPreview } from '@/lib/home-path';
import { useHomepageEnabled } from '@/hooks/use-public-settings';

export function useHomePath(): string {
  return homePath(useHomepageEnabled());
}

export function usePublicPreview(): PublicPreview {
  return publicPreview(useHomepageEnabled());
}
