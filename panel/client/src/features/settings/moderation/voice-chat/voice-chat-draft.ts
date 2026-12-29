import type { VoiceChatValue, VoiceContextChoice } from '@/features/settings/moderation/voice-chat/voice-chat-settings';
import { PRIVACY_CONTACT_MAX_LENGTH, VOICE_SETTING_RANGES, type VoiceNumberSetting } from '@/features/settings/moderation/voice-chat/voice-setting-bounds';
import { wholeNumberInRange, type WholeNumberRange } from '@/lib/whole-number';

type NumberDrafts = Readonly<Record<VoiceNumberSetting, string>>;

export interface VoiceChatDraft {
  readonly enforceVoiceMutes: boolean;
  readonly evidenceEnabled: boolean;
  readonly bufferEveryone: boolean;
  readonly contextSpeakers: VoiceContextChoice;
  readonly privacyContact: string;
  readonly numbers: NumberDrafts;
  readonly acknowledgeEvidence: boolean;
}

type VisibleDraft = Pick<VoiceChatDraft, 'evidenceEnabled' | 'contextSpeakers' | 'numbers'>;

export function draftOf({ policy, flow }: VoiceChatValue): VoiceChatDraft {
  return {
    enforceVoiceMutes: policy.enforceVoiceMutes,
    evidenceEnabled: flow.evidenceEnabled,
    bufferEveryone: flow.bufferEveryone,
    contextSpeakers: flow.contextSpeakers,
    privacyContact: flow.privacyContact,
    numbers: {
      windowSeconds: String(flow.windowSeconds),
      maxContextSpeakers: String(flow.maxContextSpeakers),
      memoryShareMb: String(policy.memoryShareMb),
      clipSeconds: String(policy.clipSeconds),
    },
    acknowledgeEvidence: false,
  };
}

export function rangesOf(numbers: NumberDrafts): Readonly<Record<VoiceNumberSetting, WholeNumberRange>> {
  const windowSeconds = wholeNumberInRange(numbers.windowSeconds, VOICE_SETTING_RANGES.windowSeconds);
  const clip = VOICE_SETTING_RANGES.clipSeconds;
  return {
    ...VOICE_SETTING_RANGES,
    clipSeconds: windowSeconds === null ? clip : { min: clip.min, max: Math.min(clip.max, windowSeconds) },
  };
}

function storedNumbers({ policy, flow }: VoiceChatValue): Record<VoiceNumberSetting, number> {
  return {
    windowSeconds: flow.windowSeconds,
    maxContextSpeakers: flow.maxContextSpeakers,
    memoryShareMb: policy.memoryShareMb,
    clipSeconds: policy.clipSeconds,
  };
}

function numbersOf(draft: VisibleDraft, stored: VoiceChatValue): Record<VoiceNumberSetting, number> | null {
  const kept = storedNumbers(stored);
  if (!draft.evidenceEnabled) return kept;
  const ranges = rangesOf(draft.numbers);
  const windowSeconds = wholeNumberInRange(draft.numbers.windowSeconds, ranges.windowSeconds);
  const memoryShareMb = wholeNumberInRange(draft.numbers.memoryShareMb, ranges.memoryShareMb);
  const clipSeconds = wholeNumberInRange(draft.numbers.clipSeconds, ranges.clipSeconds);
  const maxContextSpeakers = draft.contextSpeakers === 'targetOnly'
    ? kept.maxContextSpeakers
    : wholeNumberInRange(draft.numbers.maxContextSpeakers, ranges.maxContextSpeakers);
  if (windowSeconds === null || maxContextSpeakers === null || memoryShareMb === null || clipSeconds === null) return null;
  return { windowSeconds, maxContextSpeakers, memoryShareMb, clipSeconds };
}

export function isPrivacyContactTooLong(privacyContact: string): boolean {
  return privacyContact.trim().length > PRIVACY_CONTACT_MAX_LENGTH;
}

export function valueOf(draft: VoiceChatDraft, stored: VoiceChatValue): VoiceChatValue | null {
  const numbers = numbersOf(draft, stored);
  if (numbers === null || isPrivacyContactTooLong(draft.privacyContact)) return null;
  return {
    policy: { enforceVoiceMutes: draft.enforceVoiceMutes, memoryShareMb: numbers.memoryShareMb, clipSeconds: numbers.clipSeconds },
    flow: {
      evidenceEnabled: draft.evidenceEnabled,
      bufferEveryone: draft.bufferEveryone,
      windowSeconds: numbers.windowSeconds,
      contextSpeakers: draft.contextSpeakers,
      maxContextSpeakers: numbers.maxContextSpeakers,
      privacyContact: draft.privacyContact.trim(),
    },
  };
}
