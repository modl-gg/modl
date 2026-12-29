import { z } from "zod";
import { jsonField } from "../lib/panel/http";

export const JSON_OBJECT = z.record(z.string(), z.unknown());

type Search = { found: false } | { found: true; value: unknown };

function search(value: unknown, matches: (candidate: unknown) => boolean): Search {
  if (matches(value)) return { found: true, value };
  const children = Array.isArray(value) ? value : typeof value === "object" && value !== null ? Object.keys(value).map((key) => jsonField(value, key)) : [];
  for (const child of children) {
    const result = search(child, matches);
    if (result.found) return result;
  }
  return { found: false };
}

export function findInJson(value: unknown, matches: (candidate: unknown) => boolean): unknown {
  const result = search(value, matches);
  return result.found ? result.value : undefined;
}

export function hasInJson(value: unknown, matches: (candidate: unknown) => boolean): boolean {
  return search(value, matches).found;
}
