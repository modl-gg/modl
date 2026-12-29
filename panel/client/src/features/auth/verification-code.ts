const NOT_A_DIGIT = /\D/g;

export function verificationCodeInput(value: string, codeLength: number | null): string {
  const digits = value.replace(NOT_A_DIGIT, '');
  return codeLength === null ? digits : digits.slice(0, codeLength);
}

export function isCompleteVerificationCode(code: string, codeLength: number | null): boolean {
  return codeLength === null ? code !== '' : code.length === codeLength;
}
