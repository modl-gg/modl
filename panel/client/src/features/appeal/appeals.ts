import { useMutation } from '@tanstack/react-query';
import { fromJson, type JsonObject, type JsonValue } from '@bufbuild/protobuf';
import { z } from '@/lib/zod';
import { protoFetchOrNull, protoSend } from '@/api/proto-fetch';
import { apiErrorCode } from '@/api/http-error';
import { parseAppealFormSettings } from '@/features/appeal/appeal-form';
import type { AppealFormSettings } from '@/features/form/forms';
import { PublicPunishmentAppealInfoResponseSchema, type PublicPunishmentAppealInfoResponse } from '@proto/modl/v1/punishment_panel_pb.ts';
import { definedJsonFields, toNum } from '@/api/proto-ui';
import { CreateAppealRequestSchema, CreatePublicAppealResponseSchema } from '@proto/modl/v1/appeal_pb.ts';

const existingAppealSchema = z.object({
  id: z.string(),
  submittedDate: z.string().catch(''),
  status: z.string().catch(''),
  appealWorkflowStatus: z.string().catch(''),
  locked: z.boolean().catch(false),
});

export type ExistingAppealSummary = z.infer<typeof existingAppealSchema>;

export interface PublicPunishmentAppealInfo {
  id: string;
  type: string;
  issued: Date | null;
  expires: Date | null;
  active: boolean;
  appealable: boolean;
  playerUuid: string;
  existingAppeal: ExistingAppealSummary | null;
  appealForm: AppealFormSettings | null;
}

export type PunishmentAppealLookup =
  | { kind: 'found'; info: PublicPunishmentAppealInfo }
  | { kind: 'notFound' }
  | { kind: 'notStarted' };

function epochMillisToDate(millis: bigint | undefined): Date | null {
  return millis !== undefined && millis > 0n ? new Date(toNum(millis)) : null;
}

function mapPunishmentAppealInfo(info: PublicPunishmentAppealInfoResponse): PublicPunishmentAppealInfo {
  return {
    id: info.id,
    type: info.type,
    issued: epochMillisToDate(info.issued),
    expires: epochMillisToDate(info.expires),
    active: info.active,
    appealable: info.appealable,
    playerUuid: info.playerUuid,
    existingAppeal: existingAppealSchema.safeParse(info.existingAppeal).data ?? null,
    appealForm: info.appealForm === undefined ? null : parseAppealFormSettings(info.appealForm),
  };
}

const PUNISHMENT_NOT_STARTED_CODE = 'PUNISHMENT_NOT_STARTED';
const PUNISHMENT_NOT_ACTIVE_CODE = 'PUNISHMENT_NOT_ACTIVE';

function isPunishmentNotStartedError(error: unknown): boolean {
  return apiErrorCode(error) === PUNISHMENT_NOT_STARTED_CODE;
}

export function isPunishmentNotActiveError(error: unknown): boolean {
  return apiErrorCode(error) === PUNISHMENT_NOT_ACTIVE_CODE;
}

export async function fetchPunishmentAppealInfo(punishmentId: string): Promise<PunishmentAppealLookup> {
  try {
    const info = await protoFetchOrNull(
      PublicPunishmentAppealInfoResponseSchema,
      `/v1/public/punishment/${encodeURIComponent(punishmentId)}/appeal-info`,
    );
    return info === null ? { kind: 'notFound' } : { kind: 'found', info: mapPunishmentAppealInfo(info) };
  } catch (error) {
    if (isPunishmentNotStartedError(error)) return { kind: 'notStarted' };
    throw error;
  }
}

interface CreateAppealInput {
  punishmentId: JsonValue;
  playerUuid: JsonValue;
  email: string;
  attachments?: JsonValue;
  additionalData?: JsonValue;
  fieldLabels?: JsonValue;
}

export function useCreateAppeal() {
  return useMutation({
    mutationFn: async (appealData: CreateAppealInput) => {
      const json: JsonObject = {
        punishmentId: appealData.punishmentId,
        playerUuid: appealData.playerUuid,
        attachments: appealData.attachments ?? [],
        ...definedJsonFields({
          email: appealData.email || undefined,
          additionalData: appealData.additionalData,
          fieldLabels: appealData.fieldLabels,
        }),
      };

      return protoSend(
        'POST',
        '/v1/public/appeals',
        CreateAppealRequestSchema,
        fromJson(CreateAppealRequestSchema, json, { ignoreUnknownFields: true }),
        CreatePublicAppealResponseSchema,
      );
    },
  });
}
