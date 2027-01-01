export type UploadEndings = Readonly<Record<string, string>>;

export interface SupportSplit {
  readonly supported: readonly File[];
  readonly unsupported: readonly File[];
}

const ENDING = /\.([^.]+)\.*$/;

function contentTypeOf(fileName: string, endings: UploadEndings): string | undefined {
  const ending = ENDING.exec(fileName)?.[1]?.toLowerCase() ?? '';
  return Object.hasOwn(endings, ending) ? endings[ending] : undefined;
}

export function splitBySupport(files: readonly File[], endings: UploadEndings): SupportSplit {
  const supported: File[] = [];
  const unsupported: File[] = [];
  for (const file of files) {
    const type = contentTypeOf(file.name, endings);
    if (type === undefined) unsupported.push(file);
    else supported.push(new File([file], file.name, { type, lastModified: file.lastModified }));
  }
  return { supported, unsupported };
}

export function acceptedFiles(endings: UploadEndings): string {
  return [...new Set(Object.values(endings)), ...Object.keys(endings).map((ending) => `.${ending}`)].join(',');
}
