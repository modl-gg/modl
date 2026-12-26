export interface DocumentTitleParts {
  readonly pageName: string | null;
  readonly pathTitle: string | null;
  readonly serverName: string;
}

export function documentTitleOf({ pageName, pathTitle, serverName }: DocumentTitleParts): string {
  return [pageName ?? pathTitle ?? '', serverName].filter((part) => part !== '').join(' - ');
}
