import { AiEndpoints } from "../../lib/ai/ai-contract";
import { changeAiModeration, CHAT_ABUSE_OFFERED, restoreAiModeration, type SettingsRequest } from "../../lib/ai/ai-moderation-settings";
import { AI_STUB_PROVIDER, TRANSCRIPTION_STUB_PROVIDER } from "../../lib/ai/ai-stub";
import { jsonString } from "../../lib/panel/http";
import { expectOk } from "./flow-api";
import type { FlowContext } from "./flow-context";

export const TRANSCRIPTION_SETTINGS = "/v1/panel/settings/transcription";

export async function withTranscriptionStub(context: FlowContext, run: () => Promise<void>): Promise<void> {
  const activeProvider = jsonString((await expectOk(context, "GET", TRANSCRIPTION_SETTINGS)).json, "activeProvider") ?? "";
  const connection = `${TRANSCRIPTION_SETTINGS}/connections/${TRANSCRIPTION_STUB_PROVIDER}`;
  try {
    await expectOk(context, "PUT", connection, context.stub.connection({ model: "stub-whisper" }));
    await run();
  } finally {
    await context.api(connection, "DELETE");
    await context.api(TRANSCRIPTION_SETTINGS, "PUT", { activeProvider });
  }
}

export async function withAiModel(context: FlowContext, model: string, automated: boolean, run: () => Promise<void>): Promise<void> {
  const request: SettingsRequest = async (method, path, json) => expectOk(context, method, path, json);
  const original = (await expectOk(context, "GET", AiEndpoints.moderation)).json;
  const activeProvider = jsonString((await expectOk(context, "GET", AiEndpoints.settings)).json, "activeProvider") ?? "";
  try {
    await expectOk(context, "PUT", AiEndpoints.connection(AI_STUB_PROVIDER), context.stub.connection({ model }));
    await changeAiModeration(request, {
      enableAIReview: true,
      enableAutomatedActions: automated,
      aiPunishmentConfigsUpdate: CHAT_ABUSE_OFFERED,
    });
    await run();
  } finally {
    await restoreAiModeration(request, original);
    await context.api(AiEndpoints.connection(AI_STUB_PROVIDER), "DELETE");
    await context.api(AiEndpoints.settings, "PUT", { activeProvider });
  }
}
