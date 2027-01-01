const VISIBLE = /[^\p{White_Space}\p{Cc}\p{Default_Ignorable_Code_Point}\u2800]/u;

export function hasVisibleText(text: string | null | undefined): boolean {
  return text !== null && text !== undefined && VISIBLE.test(text);
}
