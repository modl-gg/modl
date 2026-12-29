export const PUBLIC_CUSTOM_CSS_MAX_BYTES = 1024 * 1024;

const TEXT_ENCODER = new TextEncoder();

export function customCssFits(css: string): boolean {
  return TEXT_ENCODER.encode(css).length <= PUBLIC_CUSTOM_CSS_MAX_BYTES;
}
