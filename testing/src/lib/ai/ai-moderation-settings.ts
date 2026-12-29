import { AiEndpoints } from "./ai-contract";
import { jsonField, type HttpMethod } from "../panel/http";

export const CHAT_ABUSE_ORDINAL = 6;
export const CHAT_ABUSE = String(CHAT_ABUSE_ORDINAL);
export const CHAT_ABUSE_OFFERED = {
  configs: { [CHAT_ABUSE]: { id: CHAT_ABUSE, name: "Chat Abuse", aiDescription: "Spamming, profanity or abusive language", enabled: true } },
};

export type SettingsRequest = (method: HttpMethod, path: string, json?: object) => Promise<{ readonly json: unknown }>;

export async function changeAiModeration(request: SettingsRequest, values: object): Promise<void> {
  const current = (await request("GET", AiEndpoints.moderation)).json;
  await request("PATCH", AiEndpoints.moderation, { ...values, expectedVersion: jsonField(current, "version") ?? 0 });
}

export async function restoreAiModeration(request: SettingsRequest, original: unknown): Promise<void> {
  await changeAiModeration(request, {
    enableAIReview: jsonField(original, "enableAIReview") === true,
    enableAutomatedActions: jsonField(original, "enableAutomatedActions") === true,
    aiPunishmentConfigsUpdate: { configs: jsonField(original, "aiPunishmentConfigs") ?? {} },
  });
}
