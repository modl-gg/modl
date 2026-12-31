const ELLIPSIS = '...';

export function truncateFileName(fileName: string, maxLength = 15): string {
  if (fileName.length <= maxLength) return fileName;
  const extensionStart = fileName.lastIndexOf('.');
  if (extensionStart <= 0) return `${fileName.substring(0, Math.max(0, maxLength - ELLIPSIS.length))}${ELLIPSIS}`;
  const extension = fileName.substring(extensionStart + 1);
  const name = fileName.substring(0, extensionStart);
  return `${name.substring(0, Math.max(0, maxLength - extension.length - 4))}${ELLIPSIS}.${extension}`;
}
