import { VOICE_EVIDENCE_ACKNOWLEDGEMENT } from "./acknowledgements";
import { jsonField } from "../panel/http";

export function voiceSettingsVersion(settings: unknown): string {
  return String(Number(jsonField(jsonField(settings, "_meta"), "version") ?? 0));
}

export function voiceEvidenceChange(settings: unknown, enabled: boolean, values: object = {}): object {
  return {
    ...values,
    expectedVersion: voiceSettingsVersion(settings),
    evidenceEnabled: enabled,
    acknowledgements: enabled ? [VOICE_EVIDENCE_ACKNOWLEDGEMENT] : [],
  };
}
