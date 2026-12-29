import type { PunishmentEvidenceEntry } from '../issue/punishment-request.ts';

export type PunishmentEvidenceRow = PunishmentEvidenceEntry & { readonly key: string };

const ROW_KEY_PREFIX = 'row-';

function rowNumber(row: PunishmentEvidenceRow): number {
  return Number(row.key.slice(ROW_KEY_PREFIX.length));
}

export function withNewEvidenceRow(rows: readonly PunishmentEvidenceRow[]): PunishmentEvidenceRow[] {
  const next = Math.max(0, ...rows.map(rowNumber)) + 1;
  return [...rows, { key: `${ROW_KEY_PREFIX}${next}`, text: '', file: null }];
}

export function withEvidence(
  rows: readonly PunishmentEvidenceRow[],
  key: string,
  change: Partial<PunishmentEvidenceEntry>,
): PunishmentEvidenceRow[] {
  return rows.map((row) => (row.key === key ? { ...row, ...change } : row));
}

export function withoutEvidenceRow(rows: readonly PunishmentEvidenceRow[], key: string): PunishmentEvidenceRow[] {
  return rows.filter((row) => row.key !== key);
}
