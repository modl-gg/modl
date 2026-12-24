import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const PROTO_DIRECTORY = new URL('../../proto/proto/modl/v1/', import.meta.url);
const RULE = /json_name = "(\w+)",\s*\(buf\.validate\.field\)\.int(?:32|64) = \{\s*gte: (\d+)\s*lte: (\d+)\s*\}/g;

export function protoBounds(file: string, message: string): Record<string, { min: number; max: number }> {
  const body = new RegExp(`message ${message} \\{([\\s\\S]*?)\\n\\}`, 'u').exec(readFileSync(new URL(file, PROTO_DIRECTORY), 'utf8'))?.[1];
  assert.ok(body !== undefined);
  const bounds: Record<string, { min: number; max: number }> = {};
  for (const [, field, min, max] of body.matchAll(RULE)) {
    assert.ok(field !== undefined && min !== undefined && max !== undefined);
    bounds[field] = { min: Number(min), max: Number(max) };
  }
  return bounds;
}
