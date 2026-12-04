function isPrerelease(version: string): boolean {
  return version.includes('-');
}

function lineOf(version: string): string {
  return version.split('.').slice(0, 2).join('.');
}

export function compatiblePluginVersions(release: string): string {
  return isPrerelease(release) ? release : `${lineOf(release)}.x`;
}

export function pluginRunsWith(pluginVersion: string, release: string): boolean {
  if (isPrerelease(pluginVersion) || isPrerelease(release)) return pluginVersion === release;
  return lineOf(pluginVersion) === lineOf(release);
}
