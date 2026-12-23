const ASCII_CAPITAL = /[A-Z]/g;

export function staffNameKey(name: string): string {
  return name.replace(ASCII_CAPITAL, (letter) => letter.toLowerCase());
}

export function sameStaffName(left: string, right: string): boolean {
  const key = staffNameKey(left);
  return key !== '' && key === staffNameKey(right);
}
