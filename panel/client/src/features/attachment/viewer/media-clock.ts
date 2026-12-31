interface MediaTimes {
  readonly duration: number;
  readonly currentTime: number;
  readonly seekable: Pick<TimeRanges, 'length' | 'end'>;
}

export function playableDurationMs({ duration, currentTime, seekable }: MediaTimes): number {
  if (Number.isFinite(duration)) return duration * 1000;
  const reachable = seekable.length > 0 ? seekable.end(seekable.length - 1) : 0;
  return Math.max(currentTime, Number.isFinite(reachable) ? reachable : 0) * 1000;
}
