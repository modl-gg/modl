import type { ReplaySettings } from "../contract/contract";

export const SETUP_STEPS = [
  "account",
  "import",
  "identity",
  "address",
  "email",
  "servers",
  "minecraft-account",
  "staff",
  "player-addresses",
  "ai",
  "replays",
  "content",
] as const;

export type SetupStep = (typeof SETUP_STEPS)[number];

export function setupStepEnum(step: SetupStep): string {
  return `SETUP_STEP_${step.toUpperCase().replace(/-/g, "_")}`;
}

export const SETUP_REPLAY_CHOICE: Partial<ReplaySettings> = { enabled: false, anticheatIntegration: false };
