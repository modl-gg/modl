import { useQuery } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import { z } from '@/lib/zod';
import { startRegistration } from '@simplewebauthn/browser';
import {
  RenameWebAuthnCredentialRequestSchema,
  WebAuthnCredentialMutationResponseSchema,
  WebAuthnCredentialsResponseSchema,
  type WebAuthnCredentialMetadata,
} from '@proto/modl/v1/webauthn_pb.ts';
import { CredentialProofSchema } from '@proto/modl/v1/sign_in_pb.ts';
import { apiFetch } from '@/api/api-fetch';
import { ApiHttpError, httpErrorOf } from '@/api/http-error';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { tsToIso } from '@/api/proto-ui';
import { isWebAuthnCancellation, publicKeyCreationOptionsSchema } from '@/features/auth/second-factor/webauthn';
import { useInvalidatingMutation } from '@/api/invalidating-mutation';
import type { CredentialProofInput } from '@/features/auth/sign-in';

const WEBAUTHN_PATH = '/v1/panel/auth/webauthn';
const CREDENTIALS_PATH = `${WEBAUTHN_PATH}/credentials`;
const PASSKEY_CREDENTIALS_QUERY_KEY = [CREDENTIALS_PATH] as const;

export interface PasskeyCredential {
  id: string;
  name: string;
  createdAt: string | null;
  lastUsedAt: string | null;
}

export interface PasskeyRegistration {
  name: string;
  proof: CredentialProofInput;
}

export interface PasskeyRename {
  credentialId: string;
  name: string;
}

export interface PasskeyRemoval {
  credentialId: string;
  proof: CredentialProofInput;
}

const registrationOptionsSchema = z.object({
  challengeId: z.string().min(1),
  options: publicKeyCreationOptionsSchema,
});

const credentialPath = (credentialId: string): string => `${CREDENTIALS_PATH}/${encodeURIComponent(credentialId)}`;

function mapCredential(credential: WebAuthnCredentialMetadata): PasskeyCredential {
  return {
    id: credential.id,
    name: credential.name,
    createdAt: tsToIso(credential.createdAt),
    lastUsedAt: tsToIso(credential.lastUsedAt),
  };
}

async function postJson(path: string, body?: unknown): Promise<unknown> {
  const response = await apiFetch(path, { method: 'POST', body });
  if (!response.ok) {
    throw await httpErrorOf(response);
  }
  const parsed: unknown = await response.json();
  return parsed;
}

export function usePasskeyCredentials() {
  return useQuery({
    queryKey: PASSKEY_CREDENTIALS_QUERY_KEY,
    queryFn: async (): Promise<PasskeyCredential[]> => {
      const response = await protoFetch(WebAuthnCredentialsResponseSchema, CREDENTIALS_PATH);
      return response.credentials.map(mapCredential);
    },
    retry: false,
  });
}

export type PasskeyRegistrationFailure = 'cancelled' | 'not-started' | 'failed';

export function classifyPasskeyRegistrationError(error: unknown): PasskeyRegistrationFailure {
  if (isWebAuthnCancellation(error)) return 'cancelled';
  if (error instanceof ApiHttpError || error instanceof z.ZodError) return 'not-started';
  return 'failed';
}

export function useRegisterPasskey() {
  return useInvalidatingMutation([PASSKEY_CREDENTIALS_QUERY_KEY], async ({ name, proof }: PasskeyRegistration) => {
    const { challengeId, options } = registrationOptionsSchema.parse(await postJson(`${WEBAUTHN_PATH}/register/options`, proof));
    const attestation = await startRegistration({ optionsJSON: options });
    await postJson(`${WEBAUTHN_PATH}/register/verify`, { challengeId, response: JSON.stringify(attestation), name });
  });
}

export function useRenamePasskey() {
  return useInvalidatingMutation([PASSKEY_CREDENTIALS_QUERY_KEY], async ({ credentialId, name }: PasskeyRename) => protoSend(
    'PATCH',
    credentialPath(credentialId),
    RenameWebAuthnCredentialRequestSchema,
    create(RenameWebAuthnCredentialRequestSchema, { name }),
    WebAuthnCredentialMutationResponseSchema,
  ));
}

export function useDeletePasskey() {
  return useInvalidatingMutation([PASSKEY_CREDENTIALS_QUERY_KEY], async ({ credentialId, proof }: PasskeyRemoval) => protoSend(
    'DELETE',
    credentialPath(credentialId),
    CredentialProofSchema,
    create(CredentialProofSchema, proof),
    WebAuthnCredentialMutationResponseSchema,
  ));
}
