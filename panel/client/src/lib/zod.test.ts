import test from 'node:test';
import assert from 'node:assert/strict';

const evaluatedSources: unknown[][] = [];

function refuseEvaluation(source: unknown[]): never {
  evaluatedSources.push(source);
  throw new EvalError('script-src refuses unsafe-eval');
}

globalThis.Function = new Proxy(Function, {
  apply: (_target, _thisArgument, source: unknown[]) => refuseEvaluation(source),
  construct: (_target, source: unknown[]) => refuseEvaluation(source),
});

const { z } = await import('./zod.ts');

void test('panel schemas validate without evaluating strings, which the panel CSP refuses', () => {
  const schema = z.object({ name: z.string(), count: z.number(), tags: z.array(z.object({ id: z.string() })) });

  assert.equal(schema.safeParse({ name: 'byteful', count: 1, tags: [{ id: 'a' }] }).success, true);
  assert.equal(schema.safeParse({ name: 'byteful' }).success, false);
  assert.deepEqual(evaluatedSources, []);
});
