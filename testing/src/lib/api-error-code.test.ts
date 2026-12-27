import assert from "node:assert/strict";
import test from "node:test";
import { create, toBinary } from "@bufbuild/protobuf";
import { ApiErrorSchema } from "@proto/modl/v1/errors_pb";
import { apiErrorCode, HttpStatus } from "./http";

function protobufAnswer(status: number, code: string) {
  const bytes = Buffer.from(toBinary(ApiErrorSchema, create(ApiErrorSchema, { statusCode: status, code, message: "Refused" })));
  return { status, contentType: "application/x-protobuf;charset=UTF-8", json: null, bytes };
}

await test("the machine code of an error is read from a JSON answer and from a protobuf answer", () => {
  const json = { status: HttpStatus.forbidden, contentType: "application/json", json: { code: "SERVER_KEY_SCOPE" }, bytes: Buffer.alloc(0) };
  assert.equal(apiErrorCode(json), "SERVER_KEY_SCOPE");
  assert.equal(apiErrorCode(protobufAnswer(HttpStatus.forbidden, "VOICE_SEGMENT_SPEAKER_REFUSED")), "VOICE_SEGMENT_SPEAKER_REFUSED");
});

await test("an answer without a machine code has none", () => {
  assert.equal(apiErrorCode(protobufAnswer(HttpStatus.badRequest, "")), null);
  assert.equal(apiErrorCode({ status: HttpStatus.ok, contentType: "application/x-protobuf", json: null, bytes: Buffer.from([255]) }), null);
  assert.equal(apiErrorCode({ status: HttpStatus.badRequest, contentType: "text/html", json: null, bytes: Buffer.from("<html>") }), null);
});
