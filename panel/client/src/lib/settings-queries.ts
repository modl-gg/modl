import { PUBLIC_SETTINGS_PATH } from './public-queries.ts';

const PANEL_SETTINGS_ROOT = '/v1/panel/settings';
export const PANEL_MEDIA_CONFIG_PATH = '/v1/panel/media/config';
export const PUBLIC_MEDIA_CONFIG_PATH = '/v1/public/media/config';
const SETTINGS_ROOTS: ReadonlySet<string> = new Set([
  PUBLIC_SETTINGS_PATH,
  '/v1/panel/updates',
  PANEL_MEDIA_CONFIG_PATH,
  PUBLIC_MEDIA_CONFIG_PATH,
]);

export function isSettingsQueryKey(queryKey: readonly unknown[]): boolean {
  const [root] = queryKey;
  if (typeof root !== 'string') return false;
  return root === PANEL_SETTINGS_ROOT || root.startsWith(`${PANEL_SETTINGS_ROOT}/`) || SETTINGS_ROOTS.has(root);
}
