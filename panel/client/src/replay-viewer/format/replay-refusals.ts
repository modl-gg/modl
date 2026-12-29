export const REPLAY_REFUSALS = {
  downloadEmpty: 'replay download is empty',
  fileTooLarge: 'replay file is too large',
  fileTooShort: 'replay file is too short',
  notAReplay: 'not a modl replay',
  unsupportedFormat: 'unsupported replay format',
  notGzip: 'replay data is not valid gzip',
  unpackedTooLarge: 'replay is too large',
  truncatedFrameLength: 'truncated frame length',
  frameLengthTooLarge: 'frame length too large',
  truncatedFrame: 'truncated frame',
  malformedFrame: 'malformed frame',
  firstFrameNotHeader: 'the first frame is not a header',
  duplicateHeader: 'duplicate header',
  missingHeader: 'missing header',
  stringTableTooLarge: 'string table too large',
  stringOutOfRange: 'string index out of range',
  paletteTooLarge: 'block palette too large',
  paletteWithoutAir: 'the block palette does not start with air',
  blockStateOutOfRange: 'block state out of range',
  invalidDimensionHeight: 'invalid dimension height',
  incompleteSection: 'section without every block state',
  sectionOutsideWorld: 'section outside the world',
  tooManySections: 'too many sections',
  biomeOutOfRange: 'biome index out of range',
  worldTooLarge: 'world sections too large',
  tooManyBlockEntities: 'too many block entities',
  blockOutsideWorld: 'block outside the world',
  tooManyKeyframes: 'too many keyframes',
  tooManySnapshotEntries: 'too many snapshot entries',
  batchesOutOfOrder: 'event batches out of order',
  tooManyEvents: 'too many events',
  legacyRecordLength: 'v4 record length does not match its contents',
  legacyTruncated: 'truncated v4 replay',
  legacySnapshotSize: 'invalid snapshot size',
} as const;

export type ReplayRefusal = keyof typeof REPLAY_REFUSALS;

export function isReplayRefusal(value: unknown): value is ReplayRefusal {
  return typeof value === 'string' && Object.hasOwn(REPLAY_REFUSALS, value);
}
