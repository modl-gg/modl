import { LiveChatMode, LiveVoiceMode } from '@proto/modl/v1/live_moderation_pb.ts';
import { ScreeningKind } from '@proto/modl/v1/screening_pb.ts';
import type { LiveChatModeId, LiveVoiceModeId } from './live-moderation';
import type { ScreeningKindId } from './screening/screening-settings';

export const CHAT_MODES: Readonly<Record<LiveChatMode, LiveChatModeId>> = {
  [LiveChatMode.UNSPECIFIED]: 'off',
  [LiveChatMode.OFF]: 'off',
  [LiveChatMode.MEASURE]: 'measure',
  [LiveChatMode.OBSERVE]: 'observe',
  [LiveChatMode.ACT]: 'act',
};

export const WIRE_CHAT_MODES: Readonly<Record<LiveChatModeId, LiveChatMode>> = {
  off: LiveChatMode.OFF,
  measure: LiveChatMode.MEASURE,
  observe: LiveChatMode.OBSERVE,
  act: LiveChatMode.ACT,
};

export const VOICE_MODES: Readonly<Record<LiveVoiceMode, LiveVoiceModeId>> = {
  [LiveVoiceMode.UNSPECIFIED]: 'off',
  [LiveVoiceMode.OFF]: 'off',
  [LiveVoiceMode.MEASURE]: 'measure',
  [LiveVoiceMode.OBSERVE]: 'observe',
};

export const WIRE_VOICE_MODES: Readonly<Record<LiveVoiceModeId, LiveVoiceMode>> = {
  off: LiveVoiceMode.OFF,
  measure: LiveVoiceMode.MEASURE,
  observe: LiveVoiceMode.OBSERVE,
};

export const SCREENING_KINDS: Readonly<Record<ScreeningKind, ScreeningKindId>> = {
  [ScreeningKind.UNSPECIFIED]: 'none',
  [ScreeningKind.NONE]: 'none',
  [ScreeningKind.MODERATION_API]: 'moderationApi',
  [ScreeningKind.GUARD_MODEL]: 'guardModel',
  [ScreeningKind.AI_MODEL]: 'aiModel',
};

export const WIRE_SCREENING_KINDS: Readonly<Record<ScreeningKindId, ScreeningKind>> = {
  none: ScreeningKind.NONE,
  moderationApi: ScreeningKind.MODERATION_API,
  guardModel: ScreeningKind.GUARD_MODEL,
  aiModel: ScreeningKind.AI_MODEL,
};
