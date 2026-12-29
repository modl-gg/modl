import { homePath, publicPreview, type PublicPreview } from '@/app/routes/home-path';
import { useHomepageEnabled } from '@/app/use-public-settings';

export function useHomePath(): string {
  return homePath(useHomepageEnabled());
}

export function usePublicPreview(): PublicPreview {
  return publicPreview(useHomepageEnabled());
}
