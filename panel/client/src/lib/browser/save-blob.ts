const DOWNLOAD_RELEASE_MS = 1_000;

export function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  window.setTimeout(() => { URL.revokeObjectURL(url); }, DOWNLOAD_RELEASE_MS);
}
