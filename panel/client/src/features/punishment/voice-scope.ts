import { VoiceScope } from '@proto/modl/v1/common_pb.ts';
import { MuteChannel } from '@proto/modl/v1/punishment_pb.ts';

export const VOICE_SCOPE_CHOICES = ['chat', 'chatAndVoice', 'voice'] as const;
export type VoiceScopeChoice = (typeof VOICE_SCOPE_CHOICES)[number];

export const DEFAULT_VOICE_SCOPE: VoiceScopeChoice = 'chatAndVoice';

export const VOICE_SCOPE_LABEL_KEYS: Readonly<Record<VoiceScopeChoice, string>> = {
  chat: 'voice.scope.chat',
  chatAndVoice: 'voice.scope.chatAndVoice',
  voice: 'voice.scope.voice',
};

export type MuteChannelId = 'chat' | 'voice';

export const MUTE_CHANNEL_LABEL_KEYS: Readonly<Record<MuteChannelId, string>> = {
  chat: 'voice.channel.chat',
  voice: 'voice.channel.voice',
};

export function isVoiceScopeChoice(value: string): value is VoiceScopeChoice {
  return VOICE_SCOPE_CHOICES.some((choice) => choice === value);
}

export function voiceScopeChoiceOf(scope: VoiceScope | undefined): VoiceScopeChoice | null {
  switch (scope) {
    case VoiceScope.CHAT:
      return 'chat';
    case VoiceScope.CHAT_AND_VOICE:
      return 'chatAndVoice';
    case VoiceScope.VOICE:
      return 'voice';
    case VoiceScope.UNSPECIFIED:
    case undefined:
      return null;
  }
}

export function voiceScopeOf(choice: VoiceScopeChoice): VoiceScope {
  switch (choice) {
    case 'chat':
      return VoiceScope.CHAT;
    case 'chatAndVoice':
      return VoiceScope.CHAT_AND_VOICE;
    case 'voice':
      return VoiceScope.VOICE;
  }
}

function channelIdOf(channel: MuteChannel): MuteChannelId | null {
  switch (channel) {
    case MuteChannel.CHAT:
      return 'chat';
    case MuteChannel.VOICE:
      return 'voice';
    case MuteChannel.UNSPECIFIED:
      return null;
  }
}

export function muteChannelIds(channels: readonly MuteChannel[]): MuteChannelId[] {
  const ids = channels.flatMap((channel) => channelIdOf(channel) ?? []);
  return (['chat', 'voice'] as const).filter((id) => ids.includes(id));
}
