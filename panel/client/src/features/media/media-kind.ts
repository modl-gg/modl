export type MediaKindId = 'replay' | 'voice';

const MEDIA_KIND_IDS: readonly string[] = ['replay', 'voice'] satisfies readonly MediaKindId[];

export function isMediaKindId(value: string): value is MediaKindId {
  return MEDIA_KIND_IDS.includes(value);
}
