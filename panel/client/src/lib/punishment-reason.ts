export function punishmentReason(punishment: { readonly reason?: string | undefined }): string | null {
  const reason = punishment.reason?.trim() ?? '';
  return reason === '' ? null : reason;
}
