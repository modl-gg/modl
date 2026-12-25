import type { AiConnectionInfo, AiConnectionSave } from '@/hooks/data/ai';
import { parsedPriceOf, type PriceFormat } from './price.ts';

export const MAX_TOKEN_PRICE = 1_000_000;

const TOKEN_PRICE: PriceFormat = { pattern: /^\d{1,7}(?:\.\d{1,6})?$/u, max: MAX_TOKEN_PRICE };

export interface LiveModelDraft {
  model: string;
  inputPrice: string;
  outputPrice: string;
}

export const EMPTY_LIVE_MODEL: LiveModelDraft = { model: '', inputPrice: '', outputPrice: '' };

function priceText(price: number | null | undefined): string {
  return price === null || price === undefined ? '' : String(price);
}

export function liveModelDraft(connection: AiConnectionInfo): LiveModelDraft {
  return {
    model: connection.liveModel ?? '',
    inputPrice: priceText(connection.livePrices?.inputPerMillionTokens),
    outputPrice: priceText(connection.livePrices?.outputPerMillionTokens),
  };
}

export function parsedTokenPrice(raw: string): number | null | undefined {
  return parsedPriceOf(raw, TOKEN_PRICE);
}

export function liveModelSave(provider: string, draft: LiveModelDraft): AiConnectionSave | null {
  const inputPerMillionTokens = parsedTokenPrice(draft.inputPrice);
  const outputPerMillionTokens = parsedTokenPrice(draft.outputPrice);
  if (inputPerMillionTokens === undefined || outputPerMillionTokens === undefined) return null;
  return {
    provider,
    activate: false,
    liveModel: draft.model.trim(),
    livePrices: { inputPerMillionTokens, outputPerMillionTokens },
  };
}
