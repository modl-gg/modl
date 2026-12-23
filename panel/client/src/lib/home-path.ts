import { PANEL_HOME_PATH } from './return-path.ts';

export const PUBLIC_HOME_PATH = '/';

export function homePath(homepageEnabled: boolean): string {
  return homepageEnabled ? PUBLIC_HOME_PATH : PANEL_HOME_PATH;
}

export function homepageRedirect(location: string, homepageEnabled: boolean): string | null {
  return location === PUBLIC_HOME_PATH && !homepageEnabled ? PANEL_HOME_PATH : null;
}
