export interface UpdateCheckSettings {
  checksEnabled: boolean;
  checksManagedByConfig: boolean;
}

export function canCheckNow(settings: UpdateCheckSettings): boolean {
  return settings.checksEnabled || !settings.checksManagedByConfig;
}
