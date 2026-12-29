import { join } from "node:path";
import { AI_STUB_KEY_PREFIX } from "../ai/ai-stub";

export const EMBEDDED_PANEL_LOGS = ["server.1.log", "server.log"].map((file) => join("server", "logs", file));

const PANEL_LOG_MAX_CHARS = 2_000_000;
const MIN_SECRET_LENGTH = 8;
const REDACTED = "<redacted>";
const PRINTED_CODE = /((?:code|invitation) for \S+: |(?:Setup|Owner sign-in) code: )\S+/gi;
const ISSUED_KEY = new RegExp(`(?:msk_|${AI_STUB_KEY_PREFIX})[\\w-]+`, "g");

export function lastWholeLines(text: string, maxChars: number): string {
  if (text.length <= maxChars) return text;
  const tail = text.slice(-maxChars);
  return tail.slice(tail.indexOf("\n") + 1);
}

export function withoutSecrets(text: string, secrets: readonly string[]): string {
  return secrets
    .filter((secret) => secret.length >= MIN_SECRET_LENGTH)
    .reduce((redacted, secret) => redacted.replaceAll(secret, REDACTED), text)
    .replace(PRINTED_CODE, `$1${REDACTED}`)
    .replace(ISSUED_KEY, REDACTED);
}

export function keptPanelLog(written: string, secrets: readonly string[]): string {
  return withoutSecrets(lastWholeLines(written, PANEL_LOG_MAX_CHARS), secrets);
}
