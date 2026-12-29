import { PANEL_HOME_PATH } from '@/lib/navigation/return-path.ts';

export const PUBLIC_HOME_PATH = '/';
const KNOWLEDGEBASE_PATH = '/knowledgebase';

export interface PublicPreview {
  readonly page: 'homepage' | 'knowledgebase';
  readonly path: string;
}

export function homePath(homepageEnabled: boolean): string {
  return homepageEnabled ? PUBLIC_HOME_PATH : PANEL_HOME_PATH;
}

export function publicPreview(homepageEnabled: boolean): PublicPreview {
  return homepageEnabled
    ? { page: 'homepage', path: PUBLIC_HOME_PATH }
    : { page: 'knowledgebase', path: KNOWLEDGEBASE_PATH };
}

export function homepageRedirect(location: string, homepageEnabled: boolean): string | null {
  return location === PUBLIC_HOME_PATH && !homepageEnabled ? PANEL_HOME_PATH : null;
}
