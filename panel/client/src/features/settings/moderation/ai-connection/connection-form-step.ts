export interface ConnectionFormEffects {
  readonly clearError: () => void;
  readonly showFailure: (error: unknown) => void;
  readonly clearForm: () => void;
}

export async function runConnectionFormStep(
  step: () => Promise<unknown>,
  { clearError, showFailure, clearForm }: ConnectionFormEffects,
): Promise<boolean> {
  clearError();
  try {
    await step();
  } catch (error) {
    showFailure(error);
    return false;
  }
  clearForm();
  return true;
}
