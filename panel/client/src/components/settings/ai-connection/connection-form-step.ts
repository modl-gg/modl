export interface ConnectionFormEffects {
  readonly showError: (messageKey: string | null) => void;
  readonly clearForm: () => void;
}

export async function runConnectionFormStep(
  step: () => Promise<unknown>,
  messageKeyOf: (error: unknown) => string,
  { showError, clearForm }: ConnectionFormEffects,
): Promise<boolean> {
  showError(null);
  try {
    await step();
  } catch (error) {
    showError(messageKeyOf(error));
    return false;
  }
  clearForm();
  return true;
}
