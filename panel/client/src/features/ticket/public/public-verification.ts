import { create, fromJsonString, toJson, type DescMessage, type JsonValue, type MessageShape } from '@bufbuild/protobuf';
import {
  PublicTicketVerificationRequestResponseSchema,
  PublicTicketVerificationResponseSchema,
  TicketVerificationRequiredResponseSchema,
  VerifyTicketCodeRequestSchema,
} from '@proto/modl/v1/ticket_panel_pb.ts';
import { apiErrorBodyCode, httpErrorOf } from '@/api/http-error';
import { decodeProtoResponse, READ_OPTS } from '@/api/proto-fetch';
import { publicRecordFetch, RECORD_VERIFICATION_REQUIRED, rememberPublicRecordGrant } from '@/features/ticket/public/public-record-access';

export interface PublicRecordVerificationRequired {
  requiresVerification: true;
  emailHint: string;
  recordId: string;
}

async function verificationRequirementOf(res: Response, recordId: string): Promise<PublicRecordVerificationRequired> {
  const bodyText = await res.text().catch(() => '');
  if (apiErrorBodyCode(bodyText) !== RECORD_VERIFICATION_REQUIRED) throw await httpErrorOf(res, bodyText);
  const { emailHint } = fromJsonString(TicketVerificationRequiredResponseSchema, bodyText, READ_OPTS);
  return { requiresVerification: true, emailHint, recordId };
}

export async function fetchPublicRecord<Desc extends DescMessage>(
  recordId: string,
  schema: Desc,
): Promise<MessageShape<Desc> | PublicRecordVerificationRequired | null> {
  const res = await publicRecordFetch(recordId);
  if (res.status === 404) return null;
  if (res.status === 403) return verificationRequirementOf(res, recordId);
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  return decodeProtoResponse(schema, res);
}

export async function postPublicRecord<Desc extends DescMessage>(
  recordId: string,
  subPath: string,
  body: JsonValue,
  schema: Desc,
): Promise<MessageShape<Desc>> {
  const res = await publicRecordFetch(recordId, subPath, { method: 'POST', body });
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  return decodeProtoResponse(schema, res);
}

export interface SentVerificationCode {
  emailHint: string;
  codeLength: number | null;
}

export async function requestPublicVerification(recordId: string): Promise<SentVerificationCode> {
  const res = await publicRecordFetch(recordId, '/request-verification', { method: 'POST' });
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  const sent = await decodeProtoResponse(PublicTicketVerificationRequestResponseSchema, res);
  return { emailHint: sent.emailHint, codeLength: sent.codeLength ?? null };
}

export async function verifyPublicCode(recordId: string, code: string) {
  const res = await publicRecordFetch(recordId, '/verify', {
    method: 'POST',
    body: toJson(VerifyTicketCodeRequestSchema, create(VerifyTicketCodeRequestSchema, { code })),
  });
  if (!res.ok) {
    throw await httpErrorOf(res);
  }
  const verification = await decodeProtoResponse(PublicTicketVerificationResponseSchema, res);
  if (verification.token) {
    rememberPublicRecordGrant(recordId, verification.token, 'verification');
  }
  return verification;
}
