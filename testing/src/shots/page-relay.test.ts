import assert from "node:assert/strict";
import test from "node:test";
import { relay } from "./page-relay";

interface Screen {
  id: string;
}

interface Running {
  page: number;
  startNext(): void;
  end(): void;
  fail(error: Error): void;
}

class ManualScreens {
  readonly running = new Map<string, Running>();
  readonly results: Promise<string[]>;
  private pages = 0;

  constructor(ids: readonly string[], limit: number) {
    const open = async (): Promise<{ page: number }> => {
      this.pages += 1;
      return Promise.resolve({ page: this.pages });
    };
    this.results = relay(ids.map((id): Screen => ({ id })), { limit, open }, async ({ page }, { id }, startNext) => new Promise<string>((resolve, reject) => {
      this.running.set(id, { page, startNext, end: () => { resolve(id); }, fail: reject });
    }));
  }

  async after(act: () => void): Promise<string[]> {
    act();
    await new Promise((resolve) => setImmediate(resolve));
    return [...this.running.keys()];
  }
}

await test("the next screen starts on another page while the last picture is still watched", async () => {
  const screens = new ManualScreens(["a", "b", "c"], 2);
  assert.deepEqual(await screens.after(() => undefined), ["a"]);
  assert.deepEqual(await screens.after(() => screens.running.get("a")?.startNext()), ["a", "b"]);
  assert.deepEqual(await screens.after(() => screens.running.get("b")?.startNext()), ["a", "b"]);
  assert.deepEqual(await screens.after(() => screens.running.get("a")?.end()), ["a", "b", "c"]);
  assert.deepEqual(["a", "b", "c"].map((id) => screens.running.get(id)?.page), [1, 2, 1]);
  screens.running.get("b")?.end();
  screens.running.get("c")?.end();
  assert.deepEqual(await screens.results, ["a", "b", "c"]);
});

await test("a failure while an earlier screen is watched reaches the caller", async () => {
  const screens = new ManualScreens(["a", "b"], 2);
  const failed = assert.rejects(screens.results, /the clock is stuck/);
  await screens.after(() => screens.running.get("a")?.startNext());
  await screens.after(() => screens.running.get("a")?.fail(new Error("the clock is stuck")));
  screens.running.get("b")?.end();
  await failed;
});
