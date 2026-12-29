import { UpdateVoiceChatSettingsRequestSchema } from '@proto/modl/v1/voice_panel_pb.ts';
import { inclusiveRangeOf, maxLengthOf } from '@/api/proto-bounds.ts';
import type { WholeNumberRange } from '@/lib/whole-number.ts';

export type VoiceNumberSetting = 'windowSeconds' | 'maxContextSpeakers' | 'memoryShareMb' | 'clipSeconds';

export const VOICE_SETTING_RANGES: Readonly<Record<VoiceNumberSetting, WholeNumberRange>> = {
  windowSeconds: inclusiveRangeOf(UpdateVoiceChatSettingsRequestSchema.field.windowSeconds),
  maxContextSpeakers: inclusiveRangeOf(UpdateVoiceChatSettingsRequestSchema.field.maxContextSpeakers),
  memoryShareMb: inclusiveRangeOf(UpdateVoiceChatSettingsRequestSchema.field.memoryShareMb),
  clipSeconds: inclusiveRangeOf(UpdateVoiceChatSettingsRequestSchema.field.clipSeconds),
};

export const PRIVACY_CONTACT_MAX_LENGTH = maxLengthOf(UpdateVoiceChatSettingsRequestSchema.field.privacyContact);
