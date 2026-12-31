const DOWNLOAD_RELEASE_MS = 1_000;

export function saveUrl(url: string, fileName = ''): void {
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
}

export function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  saveUrl(url, fileName);
  window.setTimeout(() => { URL.revokeObjectURL(url); }, DOWNLOAD_RELEASE_MS);
}
