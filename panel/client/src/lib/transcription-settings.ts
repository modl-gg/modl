import type { LiveTranscriptionLimitsValue, TranscriptionLimitsValue } from '@/hooks/data/transcription-settings';
import { wholeNumberInRange, type WholeNumberRange } from './whole-number.ts';

export type TranscriptionLimitField = keyof TranscriptionLimitsValue;
export type LiveTranscriptionLimitField = keyof LiveTranscriptionLimitsValue;

export const TRANSCRIPTION_LIMIT_BOUNDS: Readonly<Record<TranscriptionLimitField, WholeNumberRange>> = {
  minutesPerHour: { min: 1, max: 6_000 },
  minutesPerDay: { min: 1, max: 100_000 },
  concurrentJobs: { min: 1, max: 8 },
  maxMinutesPerClip: { min: 1, max: 60 },
  autoPerReporterPerHour: { min: 1, max: 1_000 },
  manualPerStaffPerHour: { min: 1, max: 1_000 },
};

export const LIVE_TRANSCRIPTION_LIMIT_BOUNDS: Readonly<Record<LiveTranscriptionLimitField, WholeNumberRange>> = {
  minutesPerHour: { min: 1, max: 6_000 },
  minutesPerDay: { min: 1, max: 100_000 },
  concurrentJobs: { min: 1, max: 8 },
};

export const TRANSCRIPTION_LIMIT_FIELDS: readonly TranscriptionLimitField[] = [
  'minutesPerHour',
  'minutesPerDay',
  'concurrentJobs',
  'maxMinutesPerClip',
  'autoPerReporterPerHour',
  'manualPerStaffPerHour',
];

export const LIVE_TRANSCRIPTION_LIMIT_FIELDS: readonly LiveTranscriptionLimitField[] = ['minutesPerHour', 'minutesPerDay', 'concurrentJobs'];

export const DEFAULT_TRANSCRIPTION_LIMITS: TranscriptionLimitsValue = {
  minutesPerHour: 60,
  minutesPerDay: 600,
  concurrentJobs: 1,
  maxMinutesPerClip: 10,
  autoPerReporterPerHour: 5,
  manualPerStaffPerHour: 10,
};

export const DEFAULT_LIVE_TRANSCRIPTION_LIMITS: LiveTranscriptionLimitsValue = {
  minutesPerHour: 30,
  minutesPerDay: 300,
  concurrentJobs: 1,
};

export const MAX_PRICE_PER_AUDIO_MINUTE = 1000;
export const MAX_LANGUAGES = 4;
export const MAX_HINT_TERMS = 100;
export const MAX_HINT_TERM_LENGTH = 32;

const LANGUAGE_CODE = /^[a-z]{2,3}$/u;
const DECIMAL = /^\d{1,4}(?:\.\d{1,4})?$/u;
const CODE_POINT = /./gsu;

export interface TranscriptionLimitsText {
  report: Record<TranscriptionLimitField, string>;
  live: Record<LiveTranscriptionLimitField, string>;
  price: string;
}

export interface ParsedTranscriptionLimits {
  limits: TranscriptionLimitsValue;
  liveLimits: LiveTranscriptionLimitsValue;
  pricePerAudioMinute: number | null;
}

export function limitsText(limits: TranscriptionLimitsValue, liveLimits: LiveTranscriptionLimitsValue,
  price: number | null): TranscriptionLimitsText {
  return {
    report: {
      minutesPerHour: String(limits.minutesPerHour),
      minutesPerDay: String(limits.minutesPerDay),
      concurrentJobs: String(limits.concurrentJobs),
      maxMinutesPerClip: String(limits.maxMinutesPerClip),
      autoPerReporterPerHour: String(limits.autoPerReporterPerHour),
      manualPerStaffPerHour: String(limits.manualPerStaffPerHour),
    },
    live: {
      minutesPerHour: String(liveLimits.minutesPerHour),
      minutesPerDay: String(liveLimits.minutesPerDay),
      concurrentJobs: String(liveLimits.concurrentJobs),
    },
    price: price === null ? '' : String(price),
  };
}

export function parsedPrice(raw: string): number | null | undefined {
  const trimmed = raw.trim();
  if (trimmed === '') return null;
  if (!DECIMAL.test(trimmed)) return undefined;
  const value = Number(trimmed);
  return value <= MAX_PRICE_PER_AUDIO_MINUTE ? value : undefined;
}

export function parsedLimits(text: TranscriptionLimitsText): ParsedTranscriptionLimits | null {
  const report = {
    minutesPerHour: wholeNumberInRange(text.report.minutesPerHour, TRANSCRIPTION_LIMIT_BOUNDS.minutesPerHour),
    minutesPerDay: wholeNumberInRange(text.report.minutesPerDay, TRANSCRIPTION_LIMIT_BOUNDS.minutesPerDay),
    concurrentJobs: wholeNumberInRange(text.report.concurrentJobs, TRANSCRIPTION_LIMIT_BOUNDS.concurrentJobs),
    maxMinutesPerClip: wholeNumberInRange(text.report.maxMinutesPerClip, TRANSCRIPTION_LIMIT_BOUNDS.maxMinutesPerClip),
    autoPerReporterPerHour: wholeNumberInRange(text.report.autoPerReporterPerHour, TRANSCRIPTION_LIMIT_BOUNDS.autoPerReporterPerHour),
    manualPerStaffPerHour: wholeNumberInRange(text.report.manualPerStaffPerHour, TRANSCRIPTION_LIMIT_BOUNDS.manualPerStaffPerHour),
  };
  const live = {
    minutesPerHour: wholeNumberInRange(text.live.minutesPerHour, LIVE_TRANSCRIPTION_LIMIT_BOUNDS.minutesPerHour),
    minutesPerDay: wholeNumberInRange(text.live.minutesPerDay, LIVE_TRANSCRIPTION_LIMIT_BOUNDS.minutesPerDay),
    concurrentJobs: wholeNumberInRange(text.live.concurrentJobs, LIVE_TRANSCRIPTION_LIMIT_BOUNDS.concurrentJobs),
  };
  const price = parsedPrice(text.price);
  if (report.minutesPerHour === null || report.minutesPerDay === null || report.concurrentJobs === null
    || report.maxMinutesPerClip === null || report.autoPerReporterPerHour === null || report.manualPerStaffPerHour === null
    || live.minutesPerHour === null || live.minutesPerDay === null || live.concurrentJobs === null || price === undefined) {
    return null;
  }
  return {
    limits: {
      minutesPerHour: report.minutesPerHour,
      minutesPerDay: report.minutesPerDay,
      concurrentJobs: report.concurrentJobs,
      maxMinutesPerClip: report.maxMinutesPerClip,
      autoPerReporterPerHour: report.autoPerReporterPerHour,
      manualPerStaffPerHour: report.manualPerStaffPerHour,
    },
    liveLimits: { minutesPerHour: live.minutesPerHour, minutesPerDay: live.minutesPerDay, concurrentJobs: live.concurrentJobs },
    pricePerAudioMinute: price,
  };
}

export function languagesText(languages: readonly string[]): string {
  return languages.join(', ');
}

export function parsedLanguages(raw: string): string[] | null {
  const codes = raw.split(/[\s,]+/u).map((code) => code.trim().toLowerCase()).filter((code) => code !== '');
  const unique = [...new Set(codes)];
  return unique.length <= MAX_LANGUAGES && unique.every((code) => LANGUAGE_CODE.test(code)) ? unique : null;
}

export function hintTermsText(terms: readonly string[]): string {
  return terms.join('\n');
}

export function parsedHintTerms(raw: string): string[] | null {
  const seen = new Set<string>();
  const terms: string[] = [];
  for (const line of raw.split('\n')) {
    const term = line.trim();
    if (term === '') continue;
    if ((term.match(CODE_POINT)?.length ?? 0) > MAX_HINT_TERM_LENGTH) return null;
    const folded = term.toLowerCase();
    if (seen.has(folded)) continue;
    seen.add(folded);
    terms.push(term);
  }
  return terms.length <= MAX_HINT_TERMS ? terms : null;
}

export type TranscriptionConnectionWrite = 'connection' | 'acknowledgement' | 'none';

export interface TranscriptionConnectionDraftState {
  connectionChanged: boolean;
  needsTraining: boolean;
  trainingAccepted: boolean;
  connectionExists: boolean;
}

export function transcriptionConnectionWrite(state: TranscriptionConnectionDraftState): TranscriptionConnectionWrite {
  if (state.connectionChanged) return 'connection';
  return state.needsTraining && state.trainingAccepted && state.connectionExists ? 'acknowledgement' : 'none';
}
