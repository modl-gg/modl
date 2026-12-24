import assert from "node:assert/strict";
import test from "node:test";
import { ProcessingAcknowledgementKindSchema } from "@proto/modl/v1/settings_pb";
import { LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT, REPORT_TRANSCRIPTION_ACKNOWLEDGEMENT, VOICE_EVIDENCE_ACKNOWLEDGEMENT } from "./acknowledgements";

await test("every acknowledgement the harness sends names a wire kind and a published text revision", () => {
  const wireKinds = ProcessingAcknowledgementKindSchema.values.map((value) => value.name);
  for (const { kind, textRevision } of [VOICE_EVIDENCE_ACKNOWLEDGEMENT, REPORT_TRANSCRIPTION_ACKNOWLEDGEMENT, LIVE_TRANSCRIPTION_ACKNOWLEDGEMENT]) {
    assert.ok(wireKinds.includes(kind), `${kind} is not a ProcessingAcknowledgementKind`);
    assert.ok(textRevision > 0, `${kind} has no text revision`);
  }
});
