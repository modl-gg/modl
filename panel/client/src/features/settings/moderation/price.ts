export interface PriceFormat {
  readonly pattern: RegExp;
  readonly max: number;
}

export function parsedPriceOf(raw: string, format: PriceFormat): number | null | undefined {
  const trimmed = raw.trim();
  if (trimmed === '') return null;
  if (!format.pattern.test(trimmed)) return undefined;
  const value = Number(trimmed);
  return value <= format.max ? value : undefined;
}
