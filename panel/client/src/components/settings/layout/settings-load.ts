export interface SettingsLoad {
  readonly data: unknown;
  readonly error: unknown;
  readonly isPending: boolean;
  readonly isFetching: boolean;
  readonly refetch: () => Promise<unknown>;
}

export function failedLoad(loads: readonly SettingsLoad[]): SettingsLoad | undefined {
  return loads.find((load) => load.data === undefined && load.error !== null);
}

export function isSettingsLoadReady(loads: readonly SettingsLoad[]): boolean {
  return failedLoad(loads) === undefined && loads.every((load) => !load.isPending);
}
