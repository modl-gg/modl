import { AiEndpoints } from "../lib/ai-contract";
import { AI_STUB_PROVIDER, AiStub, TRANSCRIPTION_STUB_PROVIDER } from "../lib/ai-stub";
import { jsonField, jsonString } from "../lib/http";
import { CHAT_ABUSE_ORDINAL, expectOk } from "./flow-api";
import type { FlowContext } from "./flow-context";

export const TRANSCRIPTION_SETTINGS = "/v1/panel/settings/transcription";

const CHAT_ABUSE = String(CHAT_ABUSE_ORDINAL);

export async function withTranscriptionStub(context: FlowContext, run: () => Promise<void>): Promise<void> {
  const activeProvider = jsonString((await expectOk(context, "GET", TRANSCRIPTION_SETTINGS)).json, "activeProvider") ?? "";
  const stub = await AiStub.start(context.backend.project);
  const connection = `${TRANSCRIPTION_SETTINGS}/connections/${TRANSCRIPTION_STUB_PROVIDER}`;
  try {
    await expectOk(context, "PUT", connection, stub.connection({ model: "stub-whisper" }));
    await run();
  } finally {
    await context.api(connection, "DELETE");
    await context.api(TRANSCRIPTION_SETTINGS, "PUT", { activeProvider });
    await AiStub.stop(context.backend.project);
  }
}

async function setAiModeration(context: FlowContext, values: object): Promise<void> {
  const current = (await expectOk(context, "GET", AiEndpoints.moderation)).json;
  await expectOk(context, "PATCH", AiEndpoints.moderation, { ...values, expectedVersion: jsonField(current, "version") ?? 0 });
}

export async function withAiModel(context: FlowContext, model: string, automated: boolean, run: () => Promise<void>): Promise<void> {
  const original = (await expectOk(context, "GET", AiEndpoints.moderation)).json;
  const activeProvider = jsonString((await expectOk(context, "GET", AiEndpoints.settings)).json, "activeProvider") ?? "";
  const stub = await AiStub.start(context.backend.project);
  try {
    await expectOk(context, "PUT", AiEndpoints.connection(AI_STUB_PROVIDER), stub.connection({ model }));
    await setAiModeration(context, {
      enableAIReview: true,
      enableAutomatedActions: automated,
      aiPunishmentConfigsUpdate: {
        configs: { [CHAT_ABUSE]: { id: CHAT_ABUSE, name: "Chat Abuse", aiDescription: "Spamming, profanity or abusive language", enabled: true } },
      },
    });
    await run();
  } finally {
    await setAiModeration(context, {
      enableAIReview: jsonField(original, "enableAIReview") === true,
      enableAutomatedActions: jsonField(original, "enableAutomatedActions") === true,
      aiPunishmentConfigsUpdate: { configs: jsonField(original, "aiPunishmentConfigs") ?? {} },
    });
    await context.api(AiEndpoints.connection(AI_STUB_PROVIDER), "DELETE");
    await context.api(AiEndpoints.settings, "PUT", { activeProvider });
    await AiStub.stop(context.backend.project);
  }
}
